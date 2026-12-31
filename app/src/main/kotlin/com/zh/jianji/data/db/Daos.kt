package com.zh.jianji.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** 账单表数据访问对象。 */
@Dao
interface TransactionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<TransactionEntity>)

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id AND deleted = 0")
    suspend fun getById(id: String): TransactionEntity?

    @Query("UPDATE transactions SET deleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query(
        """
        SELECT t.*,
               c.name AS categoryName,
               c.emoji AS categoryEmoji,
               c.colorHex AS categoryColor,
               a.name AS accountName,
               a.emoji AS accountEmoji,
               ta.name AS toAccountName,
               ta.emoji AS toAccountEmoji
        FROM transactions t
        LEFT JOIN categories c ON c.id = t.categoryId
        LEFT JOIN accounts a ON a.id = t.accountId
        LEFT JOIN accounts ta ON ta.id = t.toAccountId
        WHERE t.deleted = 0 AND t.occurredAt >= :start AND t.occurredAt < :end
        ORDER BY t.occurredAt DESC, t.createdAt DESC
        """
    )
    fun observeRange(start: Long, end: Long): Flow<List<TransactionDetail>>

    @Query(
        """
        SELECT COALESCE(SUM(amountCents), 0) FROM transactions
        WHERE deleted = 0 AND type = :type AND occurredAt >= :start AND occurredAt < :end
        """
    )
    fun observeSumByType(type: TxType, start: Long, end: Long): Flow<Long>

    @Query(
        """
        SELECT COALESCE(SUM(amountCents), 0) FROM transactions
        WHERE deleted = 0 AND type = :type AND occurredAt >= :start AND occurredAt < :end
        """
    )
    suspend fun sumByType(type: TxType, start: Long, end: Long): Long

    @Query(
        """
        SELECT t.categoryId AS categoryId,
               c.name AS categoryName,
               c.emoji AS categoryEmoji,
               c.colorHex AS categoryColor,
               SUM(t.amountCents) AS totalCents
        FROM transactions t
        LEFT JOIN categories c ON c.id = t.categoryId
        WHERE t.deleted = 0 AND t.type = :type AND t.occurredAt >= :start AND t.occurredAt < :end
        GROUP BY t.categoryId
        ORDER BY totalCents DESC
        """
    )
    fun observeCategorySpends(type: TxType, start: Long, end: Long): Flow<List<CategorySpendRow>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY occurredAt DESC, createdAt DESC")
    fun observeAllActive(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT categoryId, COUNT(*) AS count FROM transactions
        WHERE deleted = 0 AND categoryId IS NOT NULL AND type IN ('EXPENSE', 'INCOME')
        GROUP BY categoryId
        """
    )
    fun observeCategoryUsage(): Flow<List<CategoryUsage>>

    @Query("SELECT COUNT(*) FROM transactions WHERE deleted = 0 AND categoryId = :categoryId")
    suspend fun countByCategory(categoryId: String): Int

    @Query("SELECT * FROM transactions WHERE deleted = 0")
    suspend fun getActiveForBackup(): List<TransactionEntity>

    /** 全部导入去重键（不过滤已软删除账单：删掉的导入记录不允许再次导入）。 */
    @Query("SELECT importRef FROM transactions WHERE importRef IS NOT NULL")
    suspend fun getAllImportRefs(): List<String>

    @Query("DELETE FROM transactions")
    suspend fun clearAll()
}

/** 收支分类表数据访问对象。 */
@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE deleted = 0 AND type = :type AND archived = 0 ORDER BY sortOrder ASC, createdAt ASC")
    fun observeActive(type: TxType): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE deleted = 0 AND type = :type ORDER BY archived ASC, sortOrder ASC, createdAt ASC")
    fun observeAll(type: TxType): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countAll(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM categories WHERE type = :type")
    suspend fun maxSortOrder(type: TxType): Int

    @Query("UPDATE categories SET archived = :archived, updatedAt = :now WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean, now: Long)

    @Query("UPDATE categories SET deleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("SELECT * FROM categories WHERE deleted = 0")
    suspend fun getActiveForBackup(): List<CategoryEntity>

    @Query("DELETE FROM categories")
    suspend fun clearAll()
}

/** 资金账户表数据访问对象。 */
@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<AccountEntity>)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM accounts WHERE deleted = 0 AND archived = 0 ORDER BY sortOrder ASC, createdAt ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deleted = 0 ORDER BY archived ASC, sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM accounts WHERE deleted = 0 AND archived = 0")
    suspend fun countActive(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM accounts")
    suspend fun maxSortOrder(): Int

    @Query("UPDATE accounts SET archived = :archived, updatedAt = :now WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean, now: Long)

    @Query("SELECT * FROM accounts WHERE deleted = 0")
    suspend fun getActiveForBackup(): List<AccountEntity>

    /** 按 ID 查询账户（不过滤软删除，供账单导入恢复或重建平台默认账户）。 */
    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAnyById(id: String): AccountEntity?

    @Query("DELETE FROM accounts")
    suspend fun clearAll()
}

/** 月度预算表数据访问对象。 */
@Dao
interface BudgetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<BudgetEntity>)

    @Update
    suspend fun update(budget: BudgetEntity)

    @Query("SELECT * FROM budgets WHERE deleted = 0 AND month = :month ORDER BY scope ASC, createdAt ASC")
    fun observeMonth(month: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE deleted = 0 AND month = :month")
    suspend fun getActiveByMonth(month: String): List<BudgetEntity>

    @Query("UPDATE budgets SET deleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("SELECT * FROM budgets WHERE deleted = 0")
    suspend fun getActiveForBackup(): List<BudgetEntity>

    @Query("DELETE FROM budgets")
    suspend fun clearAll()
}

package com.zh.jianji.data.repo

import com.zh.jianji.data.db.AccountDao
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.AccountWithBalance
import com.zh.jianji.data.db.TransactionDao
import com.zh.jianji.domain.AccountBalanceCalculator
import com.zh.jianji.util.Ids
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** 账户仓储：余额由初始余额 + 有效账单实时计算，不直接维护余额字段。 */
class AccountRepository(
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao
) {
    fun observeActive(): Flow<List<AccountEntity>> = accountDao.observeActive()

    fun observeAll(): Flow<List<AccountEntity>> = accountDao.observeAll()

    fun observeWithBalances(): Flow<List<AccountWithBalance>> =
        combine(accountDao.observeAll(), transactionDao.observeAllActive()) { accounts, transactions ->
            val deltas = AccountBalanceCalculator.deltaByAccount(transactions)
            accounts.map { account ->
                AccountWithBalance(account, account.initialBalanceCents + (deltas[account.id] ?: 0L))
            }
        }

    suspend fun add(name: String, emoji: String, initialBalanceCents: Long): ActionResult {
        val clean = name.trim()
        val error = validateName(clean)
        if (error != null) return ActionResult(false, error)
        val now = System.currentTimeMillis()
        accountDao.insert(
            AccountEntity(
                id = Ids.newId(),
                name = clean,
                emoji = emoji.ifBlank { "💳" },
                initialBalanceCents = initialBalanceCents,
                sortOrder = accountDao.maxSortOrder() + 1,
                archived = false,
                createdAt = now,
                updatedAt = now,
                deleted = false
            )
        )
        return ActionResult(true, "已添加账户")
    }

    suspend fun update(account: AccountEntity, name: String, emoji: String, initialBalanceCents: Long): ActionResult {
        val clean = name.trim()
        val error = validateName(clean)
        if (error != null) return ActionResult(false, error)
        accountDao.update(
            account.copy(
                name = clean,
                emoji = emoji.ifBlank { "💳" },
                initialBalanceCents = initialBalanceCents,
                updatedAt = System.currentTimeMillis()
            )
        )
        return ActionResult(true, "已保存")
    }

    suspend fun setArchived(id: String, archived: Boolean): ActionResult {
        if (archived && accountDao.countActive() <= 1) {
            return ActionResult(false, "至少保留一个可用账户")
        }
        accountDao.setArchived(id, archived, System.currentTimeMillis())
        return ActionResult(true, if (archived) "已停用账户" else "已启用账户")
    }

    private fun validateName(name: String): String? = when {
        name.isEmpty() -> "账户名称不能为空"
        name.length > 10 -> "账户名称最多 10 个字"
        else -> null
    }
}

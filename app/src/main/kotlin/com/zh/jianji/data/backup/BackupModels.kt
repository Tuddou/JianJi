package com.zh.jianji.data.backup

import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.BudgetEntity
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import kotlinx.serialization.Serializable

/** 导出/导入的 JSON 备份结构，后续升级时通过 schemaVersion 做兼容。 */
@Serializable
data class BackupFile(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val appVersion: String = "1.0.0",
    val transactions: List<TransactionEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList()
)

sealed interface ImportResult {
    data class Success(
        val transactions: Int,
        val categories: Int,
        val accounts: Int,
        val budgets: Int
    ) : ImportResult

    data class Failure(val message: String) : ImportResult
}

/** 导入前的纯函数校验：版本、主键唯一、金额、引用关系和预算唯一性。返回 null 表示通过。 */
object BackupValidator {
    private val monthRegex = Regex("^\\d{4}-(0[1-9]|1[0-2])$")

    fun validate(file: BackupFile): String? {
        if (file.schemaVersion != 1) {
            return "不支持的备份版本：${file.schemaVersion}"
        }

        val categoryIds = mutableSetOf<String>()
        file.categories.forEachIndexed { index, category ->
            if (category.id.isBlank()) return "第 ${index + 1} 个分类缺少 id"
            if (!categoryIds.add(category.id)) return "分类 id 重复：${category.id}"
            if (category.name.isBlank()) return "分类名称不能为空"
            if (category.type == TxType.TRANSFER) return "分类类型不能是转账：${category.name}"
            if (category.emoji.isBlank()) return "分类缺少图标：${category.name}"
            if (!isHexColor(category.colorHex)) return "分类颜色格式错误：${category.name}"
        }

        val accountIds = mutableSetOf<String>()
        file.accounts.forEachIndexed { index, account ->
            if (account.id.isBlank()) return "第 ${index + 1} 个账户缺少 id"
            if (!accountIds.add(account.id)) return "账户 id 重复：${account.id}"
            if (account.name.isBlank()) return "账户名称不能为空"
            if (account.emoji.isBlank()) return "账户缺少图标：${account.name}"
        }

        val categoryTypeMap = file.categories.associate { it.id to it.type }
        val txIds = mutableSetOf<String>()
        file.transactions.forEachIndexed { index, tx ->
            if (tx.id.isBlank()) return "第 ${index + 1} 条账单缺少 id"
            if (!txIds.add(tx.id)) return "账单 id 重复：${tx.id}"
            if (tx.amountCents <= 0L) return "第 ${index + 1} 条账单金额必须大于 0"
            if (tx.accountId.isBlank() || tx.accountId !in accountIds) return "第 ${index + 1} 条账单引用了不存在的账户"
            when (tx.type) {
                TxType.EXPENSE, TxType.INCOME -> {
                    val categoryId = tx.categoryId ?: return "第 ${index + 1} 条收支账单缺少分类"
                    if (categoryId !in categoryIds) return "第 ${index + 1} 条账单引用了不存在的分类"
                    if (categoryTypeMap[categoryId] != tx.type) return "第 ${index + 1} 条账单的分类类型不匹配"
                }
                TxType.TRANSFER -> {
                    val toAccountId = tx.toAccountId ?: return "第 ${index + 1} 条转账缺少转入账户"
                    if (toAccountId !in accountIds) return "第 ${index + 1} 条转账引用了不存在的转入账户"
                    if (toAccountId == tx.accountId) return "第 ${index + 1} 条转账的转出和转入账户相同"
                    if (tx.categoryId != null) return "第 ${index + 1} 条转账不应带分类"
                }
            }
        }

        val budgetKeys = mutableSetOf<String>()
        file.budgets.forEachIndexed { index, budget ->
            if (budget.id.isBlank()) return "第 ${index + 1} 条预算缺少 id"
            if (!monthRegex.matches(budget.month)) return "预算月份格式错误：${budget.month}"
            if (budget.amountCents <= 0L) return "第 ${index + 1} 条预算金额必须大于 0"
            val categoryId = budget.categoryId
            when (budget.scope) {
                BudgetScope.TOTAL -> {
                    if (categoryId != null) return "总预算不应绑定分类"
                }
                BudgetScope.CATEGORY -> {
                    if (categoryId.isNullOrBlank() || categoryId !in categoryIds) return "分类预算引用了不存在的分类"
                    if (categoryTypeMap[categoryId] != TxType.EXPENSE) return "分类预算只能绑定支出分类"
                }
            }
            val key = "${budget.month}|${budget.scope}|${categoryId ?: ""}"
            if (!budgetKeys.add(key)) return "同一月份存在重复预算：${budget.month}"
        }
        return null
    }

    private fun isHexColor(value: String): Boolean = Regex("^#[0-9A-Fa-f]{6}$").matches(value)
}

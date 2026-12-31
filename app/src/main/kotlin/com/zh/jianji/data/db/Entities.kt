package com.zh.jianji.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 账目类型：支出、收入、转账（转账不计入收支统计和预算）。 */
@Serializable
enum class TxType { EXPENSE, INCOME, TRANSFER }

/** 预算范围：月度总预算或某个支出分类的预算。 */
@Serializable
enum class BudgetScope { TOTAL, CATEGORY }

/**
 * 账单表（同步预留字段：UUID 主键 + createdAt + updatedAt + deleted 软删除墓碑）。
 * 转账时 categoryId 为空，accountId 表示转出账户，toAccountId 表示转入账户。
 */
@Entity(
    tableName = "transactions",
    indices = [Index("occurredAt"), Index("categoryId"), Index("accountId"), Index("importRef")]
)
@Serializable
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: TxType,
    val amountCents: Long,
    val categoryId: String? = null,
    val accountId: String,
    val toAccountId: String? = null,
    val note: String = "",
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** 账单导入去重键（wechat:交易单号 / alipay:交易订单号），手工记账为 null。 */
    val importRef: String? = null
)

/** 收支分类表，内置分类与自定义分类共用，删除采用软删除，旧账单仍能关联显示。 */
@Entity(tableName = "categories", indices = [Index("type")])
@Serializable
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: TxType,
    val emoji: String,
    val colorHex: String,
    val sortOrder: Int,
    val isBuiltIn: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false
)

/** 资金账户表，余额不落库，由初始余额 + 有效账单实时计算。 */
@Entity(tableName = "accounts")
@Serializable
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val emoji: String,
    val initialBalanceCents: Long = 0,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false
)

/** 月度预算表：month 为 yyyy-MM；TOTAL 的 categoryId 为空，CATEGORY 必填。 */
@Entity(tableName = "budgets", indices = [Index("month")])
@Serializable
data class BudgetEntity(
    @PrimaryKey val id: String,
    val month: String,
    val scope: BudgetScope,
    val categoryId: String? = null,
    val amountCents: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false
)

/** 账单列表展示用的联表结果：账目 + 分类/账户名称（账户被停用或分类被软删也能显示）。 */
data class TransactionDetail(
    @Embedded val tx: TransactionEntity,
    val categoryName: String? = null,
    val categoryEmoji: String? = null,
    val categoryColor: String? = null,
    val accountName: String = "",
    val accountEmoji: String = "",
    val toAccountName: String? = null,
    val toAccountEmoji: String? = null
)

/** 统计页分类汇总查询结果。 */
data class CategorySpendRow(
    val categoryId: String?,
    val categoryName: String?,
    val categoryEmoji: String?,
    val categoryColor: String?,
    val totalCents: Long
)

/** 账户使用次数（用于判断分类能否删除）。 */
data class CategoryUsage(
    val categoryId: String,
    val count: Int
)

/** 账户 + 实时计算出的余额。 */
data class AccountWithBalance(
    val account: AccountEntity,
    val balanceCents: Long
)

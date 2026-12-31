package com.zh.jianji.domain

import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType

/** 账户余额计算：只根据有效账单推导各账户相对初始余额的变动额，不存储余额字段。 */
object AccountBalanceCalculator {
    fun deltaByAccount(transactions: List<TransactionEntity>): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        transactions.forEach { tx ->
            if (tx.deleted) return@forEach
            when (tx.type) {
                TxType.EXPENSE -> result.merge(tx.accountId, -tx.amountCents, Long::plus)
                TxType.INCOME -> result.merge(tx.accountId, tx.amountCents, Long::plus)
                TxType.TRANSFER -> {
                    result.merge(tx.accountId, -tx.amountCents, Long::plus)
                    val to = tx.toAccountId
                    if (!to.isNullOrBlank() && to != tx.accountId) {
                        result.merge(to, tx.amountCents, Long::plus)
                    }
                }
            }
        }
        return result
    }
}

/** 预算进度与超支判断。 */
object BudgetMath {
    fun remainingCents(budgetCents: Long, spentCents: Long): Long = budgetCents - spentCents

    fun isOver(budgetCents: Long, spentCents: Long): Boolean = spentCents > budgetCents

    /** 进度条比例，超支时封顶为 1f，实际超支金额由界面文字提示。 */
    fun progress(budgetCents: Long, spentCents: Long): Float {
        if (budgetCents <= 0L) return 0f
        return (spentCents.toDouble() / budgetCents.toDouble()).coerceIn(0.0, 1.0).toFloat()
    }
}

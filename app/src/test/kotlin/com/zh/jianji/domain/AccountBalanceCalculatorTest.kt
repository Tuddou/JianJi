package com.zh.jianji.domain

import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountBalanceCalculatorTest {
    private fun tx(
        id: String,
        type: TxType,
        cents: Long,
        account: String,
        to: String? = null,
        deleted: Boolean = false
    ) = TransactionEntity(
        id = id,
        type = type,
        amountCents = cents,
        categoryId = if (type == TxType.TRANSFER) null else "cat",
        accountId = account,
        toAccountId = to,
        occurredAt = 0L,
        createdAt = 0L,
        updatedAt = 0L,
        deleted = deleted
    )

    @Test
    fun deltas_includeIncomeExpenseAndTransfers() {
        val deltas = AccountBalanceCalculator.deltaByAccount(
            listOf(
                tx("1", TxType.EXPENSE, 2500, "wechat"),
                tx("2", TxType.INCOME, 10000, "bank"),
                tx("3", TxType.TRANSFER, 3000, "bank", to = "wechat"),
                tx("4", TxType.EXPENSE, 999, "wechat", deleted = true)
            )
        )
        assertEquals(500L, deltas["wechat"] ?: -1L)
        assertEquals(7000L, deltas["bank"] ?: -1L)
        assertEquals(null, deltas["cash"])
    }

    @Test
    fun transferToSameAccount_onlyDeductsOnce() {
        val deltas = AccountBalanceCalculator.deltaByAccount(
            listOf(tx("1", TxType.TRANSFER, 500, "cash", to = "cash"))
        )
        assertEquals(-500L, deltas["cash"] ?: 0L)
    }
}

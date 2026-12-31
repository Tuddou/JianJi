package com.zh.jianji.data.backup

import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.BudgetEntity
import com.zh.jianji.data.db.BudgetScope
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupValidatorTest {
    private fun category(id: String, type: TxType = TxType.EXPENSE) = CategoryEntity(
        id = id,
        name = "分类$id",
        type = type,
        emoji = "🍜",
        colorHex = "#E06C4F",
        sortOrder = 0,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun account(id: String) = AccountEntity(
        id = id,
        name = "账户$id",
        emoji = "💳",
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun tx(
        id: String,
        type: TxType = TxType.EXPENSE,
        categoryId: String? = "c1",
        accountId: String = "a1",
        toAccountId: String? = null,
        cents: Long = 100L
    ) = TransactionEntity(
        id = id,
        type = type,
        amountCents = cents,
        categoryId = categoryId,
        accountId = accountId,
        toAccountId = toAccountId,
        occurredAt = 0L,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun validFile() = BackupFile(
        schemaVersion = 1,
        exportedAt = 1L,
        transactions = listOf(
            tx("t1"),
            tx("t2", TxType.TRANSFER, categoryId = null, toAccountId = "a2")
        ),
        categories = listOf(category("c1"), category("c2", TxType.INCOME)),
        accounts = listOf(account("a1"), account("a2")),
        budgets = listOf(
            BudgetEntity(
                id = "b1",
                month = "2026-12",
                scope = BudgetScope.TOTAL,
                amountCents = 10000L,
                createdAt = 0L,
                updatedAt = 0L
            ),
            BudgetEntity(
                id = "b2",
                month = "2026-12",
                scope = BudgetScope.CATEGORY,
                categoryId = "c1",
                amountCents = 2000L,
                createdAt = 0L,
                updatedAt = 0L
            )
        )
    )

    @Test
    fun validFile_passes() {
        assertNull(BackupValidator.validate(validFile()))
    }

    @Test
    fun unsupportedVersion_fails() {
        assertNotNull(BackupValidator.validate(validFile().copy(schemaVersion = 2)))
    }

    @Test
    fun txWithWrongCategoryType_fails() {
        val file = validFile().copy(transactions = listOf(tx("t1", TxType.EXPENSE, categoryId = "c2")))
        assertNotNull(BackupValidator.validate(file))
    }

    @Test
    fun transferToSameAccount_fails() {
        val file = validFile().copy(
            transactions = listOf(tx("t1", TxType.TRANSFER, categoryId = null, accountId = "a1", toAccountId = "a1"))
        )
        assertNotNull(BackupValidator.validate(file))
    }

    @Test
    fun nonPositiveAmount_fails() {
        val file = validFile().copy(transactions = listOf(tx("t1", cents = 0L)))
        assertNotNull(BackupValidator.validate(file))
    }

    @Test
    fun budgetOnIncomeCategory_fails() {
        val file = validFile().copy(
            budgets = listOf(
                BudgetEntity(
                    id = "b1",
                    month = "2026-12",
                    scope = BudgetScope.CATEGORY,
                    categoryId = "c2",
                    amountCents = 1000L,
                    createdAt = 0L,
                    updatedAt = 0L
                )
            )
        )
        assertNotNull(BackupValidator.validate(file))
    }

    @Test
    fun duplicateBudgetKey_fails() {
        val total = BudgetEntity(
            id = "b1",
            month = "2026-12",
            scope = BudgetScope.TOTAL,
            amountCents = 10000L,
            createdAt = 0L,
            updatedAt = 0L
        )
        val file = validFile().copy(
            budgets = listOf(total, total.copy(id = "b3"))
        )
        assertNotNull(BackupValidator.validate(file))
    }

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
        val original = validFile()
        val raw = json.encodeToString(BackupFile.serializer(), original)
        val parsed = json.decodeFromString(BackupFile.serializer(), raw)
        assertEquals(original, parsed)
    }
}

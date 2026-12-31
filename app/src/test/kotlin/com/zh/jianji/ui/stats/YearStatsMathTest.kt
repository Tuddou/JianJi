package com.zh.jianji.ui.stats

import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class YearStatsMathTest {
    private fun tx(
        id: String,
        type: TxType,
        cents: Long,
        date: LocalDate,
        deleted: Boolean = false
    ): TransactionEntity {
        val millis = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return TransactionEntity(
            id = id,
            type = type,
            amountCents = cents,
            categoryId = if (type == TxType.TRANSFER) null else "cat",
            accountId = "acc",
            occurredAt = millis,
            createdAt = 0L,
            updatedAt = 0L,
            deleted = deleted
        )
    }

    @Test
    fun buildYearMonths_aggregatesTwelveMonthsAndIgnoresOtherYearsTransfersAndDeleted() {
        val months = buildYearMonths(
            2026,
            listOf(
                tx("1", TxType.EXPENSE, 1000, LocalDate.of(2026, 1, 1)),
                tx("2", TxType.INCOME, 8000, LocalDate.of(2026, 6, 15)),
                tx("3", TxType.EXPENSE, 500, LocalDate.of(2026, 12, 31)),
                tx("4", TxType.EXPENSE, 999, LocalDate.of(2025, 12, 31)),
                tx("5", TxType.EXPENSE, 777, LocalDate.of(2027, 1, 1)),
                tx("6", TxType.TRANSFER, 300, LocalDate.of(2026, 3, 3)),
                tx("7", TxType.EXPENSE, 400, LocalDate.of(2026, 12, 1), deleted = true)
            )
        )
        assertEquals(12, months.size)
        assertEquals((1..12).map { YearMonth.of(2026, it) }, months.map { it.month })
        assertEquals(1000L, months[0].expenseCents)
        assertEquals(0L, months[0].incomeCents)
        assertEquals(8000L, months[5].incomeCents)
        assertEquals(0L, months[2].expenseCents)
        assertEquals(500L, months[11].expenseCents)
        assertEquals(1500L, months.sumOf { it.expenseCents })
        assertEquals(8000L, months.sumOf { it.incomeCents })
    }

    @Test
    fun buildYearMonths_jan2027StillSeesWhole2026() {
        // 跨年后查 2026：2026-01 到 2026-12 的账单全部可见，2027-01 账单不属于 2026
        val txs = listOf(
            tx("1", TxType.EXPENSE, 1234, LocalDate.of(2026, 1, 5)),
            tx("2", TxType.EXPENSE, 5678, LocalDate.of(2026, 12, 31)),
            tx("3", TxType.INCOME, 100, LocalDate.of(2027, 1, 1))
        )
        val months = buildYearMonths(2026, txs)
        assertEquals(1234L, months.first().expenseCents)
        assertEquals(5678L, months.last().expenseCents)
        assertEquals(0L, months.sumOf { it.incomeCents })
    }

    @Test
    fun yearTotalsOf_sumsMonthsAndComputesSignedBalance() {
        val months = listOf(
            MonthTotal(YearMonth.of(2026, 1), expenseCents = 3000, incomeCents = 1000),
            MonthTotal(YearMonth.of(2026, 2), expenseCents = 1000, incomeCents = 5000)
        )
        val totals = yearTotalsOf(months)
        assertEquals(4000L, totals.expenseCents)
        assertEquals(6000L, totals.incomeCents)
        assertEquals(2000L, totals.balanceCents)

        val negative = yearTotalsOf(listOf(MonthTotal(YearMonth.of(2026, 3), 500, 100)))
        assertEquals(-400L, negative.balanceCents)
    }
}

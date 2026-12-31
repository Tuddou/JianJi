package com.zh.jianji.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class MonthWidgetSnapshotTest {
    private val december = YearMonth.of(2026, 12)

    @Test
    fun zeroDataWithoutBudget() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 0L, 0L, null))
        assertEquals("12月", snapshot.monthLabel)
        assertEquals("¥0.00", snapshot.expenseText)
        assertEquals("¥0.00", snapshot.incomeText)
        assertEquals("本月收入 ¥0.00", snapshot.compactIncomeText)
        assertEquals(BudgetState.UNSET, snapshot.budgetState)
        assertEquals("未设置本月预算 · 去设置 ›", snapshot.budgetText)
        assertEquals(0, snapshot.budgetProgress)
    }

    @Test
    fun onTrackBudget() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 128650L, 650000L, 300000L))
        assertEquals("12月", snapshot.monthLabel)
        assertEquals("¥1,286.50", snapshot.expenseText)
        assertEquals("¥6,500.00", snapshot.incomeText)
        assertEquals("本月收入 ¥6,500.00", snapshot.compactIncomeText)
        assertEquals(BudgetState.ON_TRACK, snapshot.budgetState)
        assertEquals("预算剩余 ¥1,713.50 / 总预算 ¥3,000.00", snapshot.budgetText)
        assertEquals(43, snapshot.budgetProgress)
    }

    @Test
    fun equalToBudgetIsStillOnTrack() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 300000L, 0L, 300000L))
        assertEquals(BudgetState.ON_TRACK, snapshot.budgetState)
        assertEquals("预算剩余 ¥0.00 / 总预算 ¥3,000.00", snapshot.budgetText)
        assertEquals(100, snapshot.budgetProgress)
    }

    @Test
    fun overBudgetShowsExceededAmount() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 328650L, 0L, 300000L))
        assertEquals(BudgetState.OVER, snapshot.budgetState)
        assertEquals("本月预算已超支 ¥286.50", snapshot.budgetText)
        assertEquals(100, snapshot.budgetProgress)
    }

    @Test
    fun budgetWithoutSpending() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 0L, 0L, 300000L))
        assertEquals(BudgetState.ON_TRACK, snapshot.budgetState)
        assertEquals("预算剩余 ¥3,000.00 / 总预算 ¥3,000.00", snapshot.budgetText)
        assertEquals(0, snapshot.budgetProgress)
    }

    @Test
    fun nonPositiveBudgetIsTreatedAsUnset() {
        listOf(0L, -100L).forEach { budget ->
            val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 5000L, 0L, budget))
            assertEquals(BudgetState.UNSET, snapshot.budgetState)
            assertEquals("未设置本月预算 · 去设置 ›", snapshot.budgetText)
            assertEquals(0, snapshot.budgetProgress)
        }
    }

    @Test
    fun largeAmountsKeepGrouping() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 999999999L, 999999999L, 1000000000L))
        assertEquals("¥9,999,999.99", snapshot.expenseText)
        assertEquals("¥9,999,999.99", snapshot.incomeText)
        assertEquals(BudgetState.ON_TRACK, snapshot.budgetState)
    }

    @Test
    fun contentDescriptionsCarryValuesAndActions() {
        val snapshot = MonthWidgetSnapshot.from(WidgetData(december, 128650L, 650000L, 300000L))
        assertEquals(
            "简记月度概览：本月支出 ¥1,286.50，本月收入 ¥6,500.00，预算剩余 ¥1,713.50 / 总预算 ¥3,000.00。点按查看统计",
            snapshot.cardContentDescription
        )
        assertEquals(
            "预算剩余 ¥1,713.50 / 总预算 ¥3,000.00。点按查看预算",
            snapshot.budgetContentDescription
        )
    }

    @Test
    fun layoutModeThreshold() {
        assertEquals(WidgetLayoutMode.WIDE, WidgetLayoutMode.forWidth(null))
        assertEquals(WidgetLayoutMode.WIDE, WidgetLayoutMode.forWidth(0f))
        assertEquals(WidgetLayoutMode.WIDE, WidgetLayoutMode.forWidth(-1f))
        assertEquals(WidgetLayoutMode.COMPACT, WidgetLayoutMode.forWidth(239.9f))
        assertEquals(WidgetLayoutMode.WIDE, WidgetLayoutMode.forWidth(240f))
        assertEquals(WidgetLayoutMode.WIDE, WidgetLayoutMode.forWidth(320f))
    }
}

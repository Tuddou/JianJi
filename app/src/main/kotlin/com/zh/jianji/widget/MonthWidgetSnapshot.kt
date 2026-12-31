package com.zh.jianji.widget

import com.zh.jianji.domain.BudgetMath
import com.zh.jianji.util.Money
import java.time.YearMonth
import kotlin.math.roundToInt

/** 单个卡片小部件的布局档位：宽版展示预算，窄版只保留关键数字。 */
enum class WidgetLayoutMode {
    WIDE,
    COMPACT;

    companion object {
        /** 宽度达到 240dp 用宽版；过窄时不硬塞预算区，避免金额与面板互相挤压。 */
        const val WIDE_MIN_WIDTH_DP = 240f

        fun forWidth(minWidthDp: Float?): WidgetLayoutMode =
            if (minWidthDp == null || minWidthDp <= 0f || minWidthDp >= WIDE_MIN_WIDTH_DP) WIDE else COMPACT
    }
}

/** 小部件渲染所需的当月原始数据（单位：分）。 */
data class WidgetData(
    val month: YearMonth,
    val expenseCents: Long,
    val incomeCents: Long,
    val totalBudgetCents: Long?
)

enum class BudgetState { UNSET, ON_TRACK, OVER }

/** 纯计算的展示快照：把所有金额格式化与预算判定集中在这里，方便 JVM 单测。 */
data class MonthWidgetSnapshot(
    val monthLabel: String,
    val expenseText: String,
    val incomeText: String,
    val compactIncomeText: String,
    val budgetState: BudgetState,
    val budgetText: String,
    val budgetProgress: Int
) {
    val cardContentDescription: String
        get() = "简记月度概览：本月支出 $expenseText，本月收入 $incomeText，$budgetText。点按查看统计"

    val budgetContentDescription: String
        get() = "$budgetText。点按查看预算"

    companion object {
        const val TEXT_NO_BUDGET = "未设置本月预算 · 去设置 ›"

        fun from(data: WidgetData): MonthWidgetSnapshot {
            val spent = data.expenseCents
            val budget = data.totalBudgetCents
            val incomeText = Money.format(data.incomeCents)
            val state: BudgetState
            val budgetText: String
            val progress: Int
            when {
                budget == null || budget <= 0L -> {
                    state = BudgetState.UNSET
                    budgetText = TEXT_NO_BUDGET
                    progress = 0
                }
                BudgetMath.isOver(budget, spent) -> {
                    state = BudgetState.OVER
                    budgetText = "本月预算已超支 ${Money.format(spent - budget)}"
                    progress = 100
                }
                else -> {
                    state = BudgetState.ON_TRACK
                    val remaining = BudgetMath.remainingCents(budget, spent)
                    budgetText = "预算剩余 ${Money.format(remaining)} / 总预算 ${Money.format(budget)}"
                    progress = (BudgetMath.progress(budget, spent) * 100f).roundToInt().coerceIn(0, 100)
                }
            }
            return MonthWidgetSnapshot(
                monthLabel = "${data.month.monthValue}月",
                expenseText = Money.format(spent),
                incomeText = incomeText,
                compactIncomeText = "本月收入 $incomeText",
                budgetState = state,
                budgetText = budgetText,
                budgetProgress = progress
            )
        }
    }
}

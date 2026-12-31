package com.zh.jianji.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.CategorySpendRow
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.EmptyState
import com.zh.jianji.ui.components.HeroCard
import com.zh.jianji.ui.components.MonthSwitcher
import com.zh.jianji.ui.components.PillTabs
import com.zh.jianji.ui.components.parseHexColor
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.Money
import com.zh.jianji.util.key
import java.time.YearMonth
import kotlin.math.roundToInt

@Composable
fun StatsScreen(
    onOpenBudget: (String) -> Unit,
    onOpenMonthBills: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: StatsViewModel = viewModel(factory = viewModelFactory {
        initializer {
            StatsViewModel(
                container.transactionRepository,
                container.budgetRepository,
                container.categoryRepository
            )
        }
    })
    val state by vm.ui.collectAsStateWithLifecycle()
    val isYear = state.range == StatsRange.YEAR
    val listState = rememberLazyListState()
    // 按月/按年切换时内容整体换了，回到顶部才能先看到总览/构成卡
    LaunchedEffect(state.range) { listState.scrollToItem(0) }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("统计", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            StatsRangeSwitch(range = state.range, onSelect = vm::setRange)
        }

        if (isYear) {
            YearSwitcher(
                year = state.year,
                onPrevious = vm::previousYear,
                onNext = vm::nextYear,
                canGoNext = state.year < YearMonth.now().year,
                onBackToCurrent = vm::goCurrentYear
            )
        } else {
            MonthSwitcher(
                month = state.month,
                onPrevious = vm::previousMonth,
                onNext = vm::nextMonth,
                canGoNext = state.month < YearMonth.now(),
                onBackToCurrent = vm::goCurrentMonth
            )
        }

        PillTabs(
            labels = listOf("支出", "收入"),
            selectedIndex = if (state.mode == TxType.INCOME) 1 else 0,
            onSelect = { vm.setMode(if (it == 1) TxType.INCOME else TxType.EXPENSE) }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)
        ) {
            if (isYear) {
                item(key = "year-summary") { YearSummaryCard(state.year, state.yearTotals) }
                item(key = "year-donut") { DonutCard(state) }
                item(key = "year-trend") {
                    TrendCard(
                        title = "${state.year}年各月收支",
                        trend = state.yearMonths,
                        selectedMonth = null,
                        compact = true
                    )
                }
                item(key = "year-months") {
                    YearMonthsCard(
                        months = state.yearMonths,
                        onOpenMonth = { onOpenMonthBills(it.key()) }
                    )
                }
            } else {
                item(key = "month-donut") { DonutCard(state) }
                item(key = "month-trend") {
                    TrendCard(
                        title = "近 6 个月收支趋势",
                        trend = state.trend,
                        selectedMonth = state.month
                    )
                }
                item(key = "month-budget") { BudgetCard(state.budgets, onClick = { onOpenBudget(state.month.key()) }) }
            }
        }
    }
}

/** 统计页标题右侧的「按月 / 按年」切换。 */
@Composable
private fun StatsRangeSwitch(range: StatsRange, onSelect: (StatsRange) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(StatsRange.MONTH to "按月", StatsRange.YEAR to "按年").forEach { (value, label) ->
            val selected = range == value
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/** 年份切换条：左右切年，中间显示 "YYYY年"，点击中间可回到今年。 */
@Composable
private fun YearSwitcher(
    year: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    canGoNext: Boolean,
    onBackToCurrent: () -> Unit
) {
    val current = YearMonth.now().year
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一年")
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = year != current) { onBackToCurrent() }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${year}年", style = MaterialTheme.typography.titleMedium)
            if (year != current) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "回今年",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        IconButton(onClick = onNext, enabled = canGoNext) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = "下一年",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canGoNext) 1f else 0.3f)
            )
        }
    }
}

/** 按年视图的全年总览主卡片：全年支出、收入与结余。 */
@Composable
private fun YearSummaryCard(year: Int, totals: YearTotals) {
    val hero = MaterialTheme.jianJiColors
    val onHero = hero.onHero
    HeroCard {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "${year}年 · 全年总览",
                style = MaterialTheme.typography.labelMedium,
                color = onHero.copy(alpha = 0.78f)
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "全年支出",
                        style = MaterialTheme.typography.labelMedium,
                        color = onHero.copy(alpha = 0.78f)
                    )
                    Text(
                        Money.format(totals.expenseCents),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = onHero
                    )
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.13f))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        "全年收入",
                        style = MaterialTheme.typography.labelSmall,
                        color = onHero.copy(alpha = 0.78f)
                    )
                    Text(
                        Money.format(totals.incomeCents),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = onHero
                    )
                }
            }
            HorizontalDivider(color = onHero.copy(alpha = 0.18f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "全年结余",
                    style = MaterialTheme.typography.labelMedium,
                    color = onHero.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    Money.format(totals.balanceCents),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = onHero
                )
            }
        }
    }
}

@Composable
private fun DonutCard(state: StatsUiState) {
    val extra = MaterialTheme.jianJiColors
    val isExpense = state.mode == TxType.EXPENSE
    val accent = if (isExpense) extra.expense else extra.income
    val period = if (state.range == StatsRange.YEAR) "全年" else "本月"
    val label = "$period${if (isExpense) "支出" else "收入"}"
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("$label 构成", style = MaterialTheme.typography.titleMedium)
            if (state.rows.isEmpty()) {
                EmptyState(
                    emoji = "📊",
                    title = "${period}暂无${if (isExpense) "支出" else "收入"}",
                    subtitle = "记账后这里会出现分类占比"
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DonutChart(rows = state.rows, total = state.totalCents, modifier = Modifier.size(180.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Money.format(state.totalCents),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            color = accent
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                state.rows.forEach { row ->
                    val fraction = if (state.totalCents > 0L) row.totalCents.toFloat() / state.totalCents.toFloat() else 0f
                    val color = parseHexColor(row.categoryColor ?: "#8D8D8D")
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EmojiBadge(row.categoryEmoji ?: "📦", color.copy(alpha = 0.16f), size = 30.dp, fontSize = 15.sp)
                            Spacer(Modifier.width(9.dp))
                            Text(
                                row.categoryName ?: "未分类",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    "${(fraction * 1000).roundToInt() / 10f}%",
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                Money.format(row.totalCents),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = color,
                            trackColor = color.copy(alpha = 0.14f),
                            drawStopIndicator = {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DonutChart(rows: List<CategorySpendRow>, total: Long, modifier: Modifier = Modifier) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier) {
        val strokeWidth = 26.dp.toPx()
        val inset = strokeWidth / 2f
        val topLeft = Offset(inset, inset)
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth)
        )
        if (total <= 0L) return@Canvas
        // 多分类时每段之间留一点缝隙，环形更有呼吸感
        val gap = if (rows.size > 1) 2.5f else 0f
        var startAngle = -90f
        rows.forEach { row ->
            val sweep = row.totalCents.toFloat() / total.toFloat() * 360f
            drawArc(
                color = parseHexColor(row.categoryColor ?: "#8D8D8D"),
                startAngle = startAngle + gap / 2f,
                sweepAngle = (sweep - gap).coerceAtLeast(1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth)
            )
            startAngle += sweep
        }
    }
}

/**
 * 月度/年度收支柱状图卡片。
 * 默认 6 列宽柱（按月视图近 6 个月）；compact 模式 12 列窄柱、横轴只标月份数字（按年视图 12 个月）。
 */
@Composable
private fun TrendCard(
    title: String,
    trend: List<MonthTotal>,
    selectedMonth: YearMonth?,
    compact: Boolean = false
) {
    val extra = MaterialTheme.jianJiColors
    val maxValue = remember(trend) {
        maxOf(1L, trend.maxOfOrNull { maxOf(it.expenseCents, it.incomeCents) } ?: 1L)
    }
    val barWidth = if (compact) 5.dp else 10.dp
    val barGap = if (compact) 2.dp else 4.dp
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                LegendDot(extra.expense, "支出")
                Spacer(Modifier.width(10.dp))
                LegendDot(extra.income, "收入")
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(150.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                trend.forEach { item ->
                    val isSelected = selectedMonth != null && item.month == selectedMonth
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(if (compact) 8.dp else 14.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else Color.Transparent
                            )
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(barGap)
                        ) {
                            BarColumn(extra.expense, item.expenseCents.toFloat() / maxValue.toFloat(), barWidth)
                            BarColumn(extra.income, item.incomeCents.toFloat() / maxValue.toFloat(), barWidth)
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            if (compact) "${item.month.monthValue}" else "${item.month.monthValue}月",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarColumn(color: Color, ratio: Float, width: Dp = 10.dp) {
    val height = (2f + ratio.coerceIn(0f, 1f) * 92f).dp
    val topColor = if (ratio <= 0f) color.copy(alpha = 0.22f) else color
    val bottomColor = if (ratio <= 0f) color.copy(alpha = 0.22f) else color.copy(alpha = 0.62f)
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
    )
}

/** 按年视图的 1~12 月账单清单：每月列出支出/收入，点击未到的月份以外的行可查看当月账单。 */
@Composable
private fun YearMonthsCard(
    months: List<MonthTotal>,
    onOpenMonth: (YearMonth) -> Unit
) {
    val extra = MaterialTheme.jianJiColors
    val now = YearMonth.now()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("各月账单", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "点击月份查看当月账单",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            months.forEachIndexed { index, item ->
                val future = item.month > now
                val hasData = item.expenseCents > 0L || item.incomeCents > 0L
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !future) { onOpenMonth(item.month) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${item.month.monthValue}月",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (future) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(46.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        when {
                            future -> Text(
                                "未到",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            !hasData -> Text(
                                "暂无账单",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            else -> {
                                MonthAmountLine("支出", item.expenseCents, extra.expense)
                                MonthAmountLine("收入", item.incomeCents, extra.income)
                            }
                        }
                    }
                    if (!future) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "查看${item.month.monthValue}月账单",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthAmountLine(label: String, cents: Long, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )
        Text(
            Money.format(cents),
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum"
            ),
            color = if (cents > 0L) color else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BudgetCard(budgets: List<BudgetProgressUi>, onClick: () -> Unit) {
    val extra = MaterialTheme.jianJiColors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("本月预算执行", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClick) { Text("管理预算") }
            }
            if (budgets.isEmpty()) {
                Text(
                    "本月还没有设置预算，点击右上角「管理预算」去设置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                budgets.forEach { item ->
                    val barColor = when {
                        item.isOver -> MaterialTheme.colorScheme.error
                        item.title == "总预算" -> MaterialTheme.colorScheme.primary
                        else -> parseHexColor(item.colorHex)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EmojiBadge(item.emoji, barColor.copy(alpha = 0.15f), size = 30.dp, fontSize = 15.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (item.isOver) "超支 ${Money.format(-item.remainingCents)}" else "剩余 ${Money.format(item.remainingCents)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = if (item.isOver) MaterialTheme.colorScheme.error else extra.income
                            )
                        }
                        LinearProgressIndicator(
                            progress = { item.progress },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                            color = barColor,
                            trackColor = barColor.copy(alpha = 0.15f),
                            drawStopIndicator = {}
                        )
                        Text(
                            "已用 ${Money.format(item.spentCents)} / 预算 ${Money.format(item.budgetCents)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

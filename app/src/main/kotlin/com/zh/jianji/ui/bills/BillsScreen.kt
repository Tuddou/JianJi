package com.zh.jianji.ui.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.TransactionDetail
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.components.EmptyState
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.MonthSwitcher
import com.zh.jianji.ui.components.parseHexColor
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun BillsScreen(
    onOpenTransaction: (String) -> Unit,
    requestedMonthKey: String? = null,
    onRequestedMonthHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: BillsViewModel = viewModel(factory = viewModelFactory {
        initializer { BillsViewModel(container.transactionRepository) }
    })
    val state by vm.ui.collectAsStateWithLifecycle()

    // 从统计页按年视图点某个月份跳转过来：直接切到目标月份
    LaunchedEffect(requestedMonthKey) {
        if (requestedMonthKey != null) {
            runCatching { YearMonth.parse(requestedMonthKey) }.getOrNull()?.let(vm::goToMonth)
            onRequestedMonthHandled()
        }
    }
    val extra = MaterialTheme.jianJiColors
    val today = LocalDate.now()
    val grouped = remember(state.items) {
        state.items.groupBy { DateUtils.toLocalDate(it.tx.occurredAt) }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "账单",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 8.dp)
        )

        MonthSwitcher(
            month = state.month,
            onPrevious = vm::previousMonth,
            onNext = vm::nextMonth,
            canGoNext = state.month < YearMonth.now(),
            onBackToCurrent = vm::goCurrentMonth
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MonthSummaryCard(
                label = "支出",
                amountCents = state.expenseCents,
                color = extra.expense,
                modifier = Modifier.weight(1f)
            )
            MonthSummaryCard(
                label = "收入",
                amountCents = state.incomeCents,
                color = extra.income,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("搜索备注、分类、账户、金额") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { vm.setQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf<Pair<TxType?, String>>(
                null to "全部",
                TxType.EXPENSE to "支出",
                TxType.INCOME to "收入",
                TxType.TRANSFER to "转账"
            ).forEach { (type, label) ->
                val selected = state.typeFilter == type
                Surface(
                    onClick = { vm.setFilter(type) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (state.items.isEmpty() && !state.loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val searching = state.query.isNotBlank() || state.typeFilter != null
                EmptyState(
                    emoji = if (state.query.isNotBlank()) "🔍" else "🧾",
                    title = if (searching) "没有找到匹配的账单" else "这个月还没有记账",
                    subtitle = if (searching) "换个关键词或筛选条件试试" else "回到首页，输入金额点保存就能记一笔"
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                grouped.forEach { (day, list) ->
                    item(key = "header-$day") {
                        DayHeader(day = day, list = list, today = today)
                    }
                    items(list, key = { it.tx.id }) { detail ->
                        TransactionRow(detail = detail, onClick = { onOpenTransaction(detail.tx.id) })
                    }
                }
            }
        }
    }
}

/** 账单页顶部月度收支小卡片。 */
@Composable
private fun MonthSummaryCard(
    label: String,
    amountCents: Long,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                Money.format(amountCents),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = color
            )
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate, list: List<TransactionDetail>, today: LocalDate) {
    val extra = MaterialTheme.jianJiColors
    val dayExpense = list.filter { it.tx.type == TxType.EXPENSE }.sumOf { it.tx.amountCents }
    val dayIncome = list.filter { it.tx.type == TxType.INCOME }.sumOf { it.tx.amountCents }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            DateUtils.formatDayHeader(day, today),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (dayExpense > 0L) {
            Text(
                "支 ${Money.format(dayExpense)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = extra.expense,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        if (dayIncome > 0L) {
            Text(
                "收 ${Money.format(dayIncome)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = extra.income
            )
        }
    }
}

@Composable
private fun TransactionRow(detail: TransactionDetail, onClick: () -> Unit) {
    val tx = detail.tx
    val extra = MaterialTheme.jianJiColors
    val amountColor = when (tx.type) {
        TxType.EXPENSE -> extra.expense
        TxType.INCOME -> extra.income
        TxType.TRANSFER -> extra.transfer
    }
    val title = if (tx.type == TxType.TRANSFER) "转账" else detail.categoryName ?: "未分类"
    val subtitle = buildString {
        if (tx.type == TxType.TRANSFER) {
            append(detail.accountName.ifBlank { "未知账户" })
            append(" → ")
            append(detail.toAccountName ?: "未知账户")
        } else {
            append(detail.accountName.ifBlank { "未知账户" })
        }
        if (tx.note.isNotBlank()) {
            append(" · ")
            append(tx.note)
        }
    }
    val amountText = when (tx.type) {
        TxType.EXPENSE -> "-${Money.format(tx.amountCents)}"
        TxType.INCOME -> "+${Money.format(tx.amountCents)}"
        TxType.TRANSFER -> Money.format(tx.amountCents)
    }
    val emoji = if (tx.type == TxType.TRANSFER) "🔁" else detail.categoryEmoji ?: "📦"
    val badgeBg = if (tx.type == TxType.TRANSFER) {
        extra.transferSoft
    } else {
        parseHexColor(detail.categoryColor ?: "#8D8D8D").copy(alpha = 0.16f)
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmojiBadge(emoji, badgeBg, size = 42.dp, fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                amountText,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = amountColor
            )
        }
    }
}

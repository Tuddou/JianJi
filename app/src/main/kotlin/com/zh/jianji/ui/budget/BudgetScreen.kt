package com.zh.jianji.ui.budget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.BudgetEntity
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.domain.BudgetMath
import com.zh.jianji.ui.components.AmountInputDialog
import com.zh.jianji.ui.components.BackTopBar
import com.zh.jianji.ui.components.ConfirmDialog
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.HeroCard
import com.zh.jianji.ui.components.MonthSwitcher
import com.zh.jianji.ui.components.parseHexColor
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import java.time.YearMonth

@Composable
fun BudgetScreen(
    initialMonthKey: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val initialMonth = remember(initialMonthKey) {
        runCatching { initialMonthKey?.let { YearMonth.parse(it) } }.getOrNull() ?: YearMonth.now()
    }
    val vm: BudgetViewModel = viewModel(key = "budget-${initialMonthKey ?: "now"}", factory = viewModelFactory {
        initializer {
            BudgetViewModel(
                container.budgetRepository,
                container.transactionRepository,
                container.categoryRepository,
                initialMonth
            )
        }
    })
    val state by vm.ui.collectAsStateWithLifecycle()
    val extra = MaterialTheme.jianJiColors
    val snackbarHostState = remember { SnackbarHostState() }

    var showTotalDialog by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var editingCategoryBudget by remember { mutableStateOf<BudgetEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<BudgetEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short) }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { BackTopBar(title = "预算设置", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MonthSwitcher(
                month = state.month,
                onPrevious = vm::previousMonth,
                onNext = vm::nextMonth,
                onBackToCurrent = vm::goCurrentMonth
            )

            val totalBudget = state.totalBudget
            val totalSpent = state.totalExpenseCents

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "total") {
                    val onHero = extra.onHero
                    HeroCard {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "总预算",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = onHero,
                                    modifier = Modifier.weight(1f)
                                )
                                if (totalBudget != null) {
                                    IconButton(onClick = { showTotalDialog = true }) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = "修改总预算",
                                            tint = onHero.copy(alpha = 0.9f)
                                        )
                                    }
                                    IconButton(onClick = { deleteTarget = totalBudget }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除总预算",
                                            tint = extra.heroAccent
                                        )
                                    }
                                }
                            }
                            if (totalBudget == null) {
                                Text(
                                    "还没设置 ${DateUtils.formatMonthTitle(state.month)} 的总预算",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = onHero.copy(alpha = 0.85f)
                                )
                                Button(
                                    onClick = { showTotalDialog = true },
                                    modifier = Modifier.fillMaxWidth().height(44.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = onHero,
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                ) {
                                    Text("设置总预算")
                                }
                            } else {
                                val budgetCents = totalBudget.amountCents
                                val over = BudgetMath.isOver(budgetCents, totalSpent)
                                val remaining = BudgetMath.remainingCents(budgetCents, totalSpent)
                                val progress = BudgetMath.progress(budgetCents, totalSpent)
                                Text(
                                    Money.format(budgetCents),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = onHero
                                )
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                    color = if (over) extra.heroAccent else onHero,
                                    trackColor = onHero.copy(alpha = 0.22f),
                                    drawStopIndicator = {}
                                )
                                Row(Modifier.fillMaxWidth()) {
                                    Text(
                                        "已用 ${Money.format(totalSpent)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = onHero.copy(alpha = 0.85f),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        if (over) "超支 ${Money.format(-remaining)}" else "剩余 ${Money.format(remaining)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = if (over) extra.heroAccent else onHero
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "category-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("分类预算", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::copyFromPreviousMonth) { Text("沿用上月预算") }
                    }
                }

                if (state.categoryBudgets.isEmpty()) {
                    item(key = "category-empty") {
                        Text(
                            "还没有分类预算，可以单独给餐饮、交通等分类设上限；也可以点「沿用上月预算」一键复制。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                val categoryById = state.expenseCategories.associateBy { it.id }
                items(state.categoryBudgets, key = { it.id }) { budget ->
                    val category = budget.categoryId?.let { categoryById[it] }
                    CategoryBudgetRow(
                        budget = budget,
                        category = category,
                        spentCents = budget.categoryId?.let { state.categorySpent[it] } ?: 0L,
                        onEdit = {
                            editingCategoryBudget = budget
                            showCategoryDialog = true
                        },
                        onDelete = { deleteTarget = budget }
                    )
                }

                item(key = "add-category") {
                    OutlinedButton(
                        onClick = {
                            editingCategoryBudget = null
                            showCategoryDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("添加分类预算")
                    }
                }
            }
        }
    }

    if (showTotalDialog) {
        AmountInputDialog(
            title = "设置${DateUtils.formatMonthTitle(state.month)}总预算",
            initialInput = state.totalBudget?.let { Money.centsToInput(it.amountCents) } ?: "",
            hint = "总预算用于控制整月支出，可在首页和统计页看到进度。",
            confirmLabel = "保存",
            onConfirm = { cents ->
                vm.setTotalBudget(cents)
                showTotalDialog = false
            },
            onDismiss = { showTotalDialog = false }
        )
    }

    if (showCategoryDialog) {
        CategoryBudgetDialog(
            categories = state.expenseCategories,
            existingBudget = editingCategoryBudget,
            budgetedCategoryIds = state.categoryBudgets.mapNotNull { it.categoryId }.toSet(),
            onDismiss = { showCategoryDialog = false },
            onConfirm = { categoryId, cents ->
                vm.setCategoryBudget(categoryId, cents)
                showCategoryDialog = false
            }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除这条预算？",
            text = "只删除 ${DateUtils.formatMonthTitle(state.month)} 的这条预算，不影响账单记录。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.removeBudget(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun CategoryBudgetRow(
    budget: BudgetEntity,
    category: CategoryEntity?,
    spentCents: Long,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val extra = MaterialTheme.jianJiColors
    val accent = parseHexColor(category?.colorHex ?: "#8D8D8D")
    val over = BudgetMath.isOver(budget.amountCents, spentCents)
    val remaining = BudgetMath.remainingCents(budget.amountCents, spentCents)
    val progress = BudgetMath.progress(budget.amountCents, spentCents)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmojiBadge(category?.emoji ?: "📦", accent.copy(alpha = 0.16f), size = 36.dp, fontSize = 17.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        category?.name ?: "已删除分类",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (over) "超支 ${Money.format(-remaining)}" else "剩余 ${Money.format(remaining)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (over) MaterialTheme.colorScheme.error else extra.income
                    )
                }
                Text(
                    Money.format(budget.amountCents),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(end = 4.dp)
                )
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "修改预算", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除预算", tint = MaterialTheme.colorScheme.error)
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                color = if (over) MaterialTheme.colorScheme.error else accent,
                trackColor = accent.copy(alpha = 0.15f),
                drawStopIndicator = {}
            )
            Text(
                "已用 ${Money.format(spentCents)} / 预算 ${Money.format(budget.amountCents)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 分类预算弹窗：选择支出分类 + 输入金额；修改时分类固定。 */
@Composable
private fun CategoryBudgetDialog(
    categories: List<CategoryEntity>,
    existingBudget: BudgetEntity?,
    budgetedCategoryIds: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (categoryId: String, amountCents: Long) -> Unit
) {
    val isEdit = existingBudget != null
    var selectedCategoryId by remember {
        mutableStateOf(
            existingBudget?.categoryId
                ?: categories.firstOrNull { it.id !in budgetedCategoryIds }?.id
                ?: categories.firstOrNull()?.id
        )
    }
    var amountText by remember {
        mutableStateOf(existingBudget?.let { Money.centsToInput(it.amountCents) } ?: "")
    }
    var amountError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "修改分类预算" else "添加分类预算") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("支出分类", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (isEdit) {
                    val fixed = categories.firstOrNull { it.id == existingBudget.categoryId }
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            "${fixed?.emoji ?: "📦"} ${fixed?.name ?: "已删除分类"}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                } else if (categories.isEmpty()) {
                    Text("暂无支出分类，请先到「我的 - 分类管理」添加或启用", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories, key = { it.id }) { category ->
                            val selected = category.id == selectedCategoryId
                            Surface(
                                onClick = { selectedCategoryId = category.id },
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    "${category.emoji} ${category.name}",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        amountError = null
                    },
                    label = { Text("预算金额") },
                    prefix = { Text("¥") },
                    singleLine = true,
                    isError = amountError != null,
                    supportingText = amountError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val categoryId = selectedCategoryId
                val cents = Money.parseDecimalToCents(amountText)
                when {
                    categoryId == null -> amountError = "请选择分类"
                    cents == null || cents <= 0L -> amountError = "请输入大于 0 的金额，最多两位小数"
                    else -> onConfirm(categoryId, cents)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

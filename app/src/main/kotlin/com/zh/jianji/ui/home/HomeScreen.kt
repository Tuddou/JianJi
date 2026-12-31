package com.zh.jianji.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewmodel.initializer
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.components.AccountPickerSheet
import com.zh.jianji.ui.components.AmountDisplay
import com.zh.jianji.ui.components.AppDatePickerDialog
import com.zh.jianji.ui.components.CategoryGrid
import com.zh.jianji.ui.components.HeroCard
import com.zh.jianji.ui.components.Keypad
import com.zh.jianji.ui.components.MetaChip
import com.zh.jianji.ui.components.NoteEditDialog
import com.zh.jianji.ui.components.PillTabs
import com.zh.jianji.ui.components.TransferAccountsCard
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import java.time.YearMonth

@Composable
fun HomeScreen(
    onOpenBudget: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: HomeViewModel = viewModel(factory = viewModelFactory {
        initializer {
            HomeViewModel(
                container.transactionRepository,
                container.categoryRepository,
                container.accountRepository,
                container.budgetRepository
            )
        }
    })
    val state by vm.ui.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAccountSheet by remember { mutableStateOf(false) }
    var showToAccountSheet by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            val undoId = event.undoId
            if (undoId != null) {
                val result = snackbarHostState.showSnackbar(
                    message = event.message,
                    actionLabel = "撤销",
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) vm.undoSave(undoId)
            } else {
                snackbarHostState.showSnackbar(event.message, duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("简记", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${DateUtils.formatMonthTitle(YearMonth.now())} · 随手记一笔",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OverviewCard(state = state, onClick = onOpenBudget)

            PillTabs(
                labels = listOf("支出", "收入", "转账"),
                selectedIndex = state.type.ordinal,
                onSelect = { vm.selectType(TxType.entries[it]) }
            )

            when (state.type) {
                TxType.TRANSFER -> TransferAccountsCard(
                    accounts = state.accounts,
                    fromId = state.selectedAccountId,
                    toId = state.selectedToAccountId,
                    onPickFrom = { showAccountSheet = true },
                    onPickTo = { showToAccountSheet = true },
                    modifier = Modifier.weight(1f)
                )
                else -> CategoryGrid(
                    categories = state.categories,
                    selectedId = state.selectedCategoryId,
                    onSelect = { vm.selectCategory(it) },
                    modifier = Modifier.weight(1f)
                )
            }

            AmountDisplay(input = state.amountInput, type = state.type)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.type != TxType.TRANSFER) {
                    val account = state.accounts.firstOrNull { it.id == state.selectedAccountId }
                    MetaChip(
                        label = account?.name ?: "选择账户",
                        leadingEmoji = account?.emoji,
                        onClick = { showAccountSheet = true }
                    )
                }
                MetaChip(
                    label = DateUtils.formatDateChip(state.occurredAt),
                    leadingIcon = Icons.Rounded.CalendarMonth,
                    onClick = { showDatePicker = true }
                )
                MetaChip(
                    label = state.note.ifBlank { "备注" },
                    leadingIcon = Icons.Rounded.EditNote,
                    active = state.note.isNotBlank(),
                    onClick = { showNoteDialog = true }
                )
            }

            Keypad(
                onKey = vm::onKey,
                onBackspace = vm::onBackspace,
                onSave = vm::save,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }

    if (showAccountSheet) {
        AccountPickerSheet(
            title = if (state.type == TxType.TRANSFER) "选择转出账户" else "选择账户",
            accounts = state.accounts,
            selectedId = state.selectedAccountId,
            onSelect = {
                vm.selectAccount(it)
                showAccountSheet = false
            },
            onDismiss = { showAccountSheet = false }
        )
    }
    if (showToAccountSheet) {
        AccountPickerSheet(
            title = "选择转入账户",
            accounts = state.accounts,
            selectedId = state.selectedToAccountId,
            onSelect = {
                vm.selectToAccount(it)
                showToAccountSheet = false
            },
            onDismiss = { showToAccountSheet = false }
        )
    }
    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = state.occurredAt,
            onConfirm = {
                vm.setDateFromPicker(it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
    if (showNoteDialog) {
        NoteEditDialog(
            initial = state.note,
            onConfirm = {
                vm.setNote(it)
                showNoteDialog = false
            },
            onDismiss = { showNoteDialog = false }
        )
    }
}

/** 首页顶部本月概览卡：支出、收入、总预算进度，点击进入预算设置。 */
@Composable
private fun OverviewCard(state: HomeUiState, onClick: () -> Unit) {
    val hero = MaterialTheme.jianJiColors
    val onHero = hero.onHero
    val totalBudget = state.totalBudgetCents
    HeroCard(onClick = onClick) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "本月支出",
                        style = MaterialTheme.typography.labelMedium,
                        color = onHero.copy(alpha = 0.78f)
                    )
                    Text(
                        Money.format(state.monthExpenseCents),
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
                        "本月收入",
                        style = MaterialTheme.typography.labelSmall,
                        color = onHero.copy(alpha = 0.78f)
                    )
                    Text(
                        Money.format(state.monthIncomeCents),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = onHero
                    )
                }
            }
            if (totalBudget != null && totalBudget > 0L) {
                val spent = state.monthExpenseCents
                val over = spent > totalBudget
                val progress = (spent.toDouble() / totalBudget.toDouble()).coerceIn(0.0, 1.0).toFloat()
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    color = if (over) hero.heroAccent else onHero,
                    trackColor = onHero.copy(alpha = 0.2f),
                    drawStopIndicator = {}
                )
                Text(
                    if (over) {
                        "本月预算已超支 ${Money.format(spent - totalBudget)}"
                    } else {
                        "预算剩余 ${Money.format(totalBudget - spent)} / 总预算 ${Money.format(totalBudget)}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (over) hero.heroAccent else onHero.copy(alpha = 0.9f),
                    maxLines = 1
                )
            } else {
                Text(
                    "未设置本月预算 · 点这里去设置 ›",
                    style = MaterialTheme.typography.labelMedium,
                    color = onHero.copy(alpha = 0.9f)
                )
            }
        }
    }
}

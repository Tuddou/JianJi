package com.zh.jianji.ui.edit

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.components.AccountPickerSheet
import com.zh.jianji.ui.components.AmountDisplay
import com.zh.jianji.ui.components.AppDatePickerDialog
import com.zh.jianji.ui.components.BackTopBar
import com.zh.jianji.ui.components.CategoryGrid
import com.zh.jianji.ui.components.ConfirmDialog
import com.zh.jianji.ui.components.EmptyState
import com.zh.jianji.ui.components.Keypad
import com.zh.jianji.ui.components.MetaChip
import com.zh.jianji.ui.components.NoteEditDialog
import com.zh.jianji.ui.components.TransferAccountsCard
import com.zh.jianji.ui.components.txTypeColor
import com.zh.jianji.ui.components.txTypeLabel
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.util.DateUtils

@Composable
fun EditTransactionScreen(
    txId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: EditTransactionViewModel = viewModel(key = "edit-$txId", factory = viewModelFactory {
        initializer {
            EditTransactionViewModel(
                txId,
                container.transactionRepository,
                container.categoryRepository,
                container.accountRepository
            )
        }
    })
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showAccountSheet by remember { mutableStateOf(false) }
    var showToAccountSheet by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is EditEvent.Finished -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                    onBack()
                }
                is EditEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message, duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            BackTopBar(
                title = "编辑账单",
                onBack = onBack,
                actions = {
                    if (!state.loading && !state.notFound) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "删除账单",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }

            state.notFound -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) { EmptyState(emoji = "🧾", title = "账单不存在或已删除", subtitle = "返回列表看看其他账单吧") }

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val color = txTypeColor(state.type)
                    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
                        Text(
                            txTypeLabel(state.type),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            color = color,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }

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
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                    saveLabel = "保存修改",
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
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
    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "删除这笔账单？",
            text = "删除后账户余额和本月统计会同步更新，此操作不可恢复。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                showDeleteConfirm = false
                vm.delete()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

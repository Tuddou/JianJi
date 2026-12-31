package com.zh.jianji.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.AccountWithBalance
import com.zh.jianji.ui.components.BackTopBar
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.EmojiPickerRow
import com.zh.jianji.ui.components.HeroCard
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.Money

@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: AccountsViewModel = viewModel(factory = viewModelFactory {
        initializer { AccountsViewModel(container.accountRepository) }
    })
    val items by vm.items.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AccountEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short) }
    }

    val active = items.filter { !it.account.archived }
    val archived = items.filter { it.account.archived }
    val totalBalance = active.sumOf { it.balanceCents }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { BackTopBar(title = "账户管理", onBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = null
                    showDialog = true
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("添加账户") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") { TotalBalanceCard(totalCents = totalBalance, activeCount = active.size) }
            items(active, key = { it.account.id }) { item ->
                AccountRow(
                    item = item,
                    onClick = {
                        editing = item.account
                        showDialog = true
                    },
                    onToggleArchive = { vm.setArchived(item.account.id, true) }
                )
            }
            if (archived.isNotEmpty()) {
                item(key = "archived-header") {
                    Text(
                        "已停用账户（历史账单仍保留）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                    )
                }
                items(archived, key = { it.account.id }) { item ->
                    AccountRow(
                        item = item,
                        onClick = {
                            editing = item.account
                            showDialog = true
                        },
                        onToggleArchive = { vm.setArchived(item.account.id, false) }
                    )
                }
            }
        }
    }

    if (showDialog) {
        AccountEditDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onConfirm = { name, emoji, balanceCents ->
                val target = editing
                if (target == null) {
                    vm.add(name, emoji, balanceCents)
                } else {
                    vm.update(target, name, emoji, balanceCents)
                }
                showDialog = false
            }
        )
    }
}

@Composable
private fun TotalBalanceCard(totalCents: Long, activeCount: Int) {
    val hero = MaterialTheme.jianJiColors
    val onHero = hero.onHero
    HeroCard {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "可用账户总余额",
                style = MaterialTheme.typography.labelMedium,
                color = onHero.copy(alpha = 0.8f)
            )
            Text(
                Money.format(totalCents),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (totalCents < 0L) hero.heroAccent else onHero
            )
            Text(
                "$activeCount 个可用账户 · 余额 = 初始余额 + 有效账单",
                style = MaterialTheme.typography.labelSmall,
                color = onHero.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun AccountRow(
    item: AccountWithBalance,
    onClick: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val account = item.account
    val archived = account.archived
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmojiBadge(
                emoji = account.emoji,
                background = if (archived) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer,
                size = 42.dp,
                fontSize = 20.sp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        account.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    if (archived) {
                        Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(
                                "已停用",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    "初始余额 ${Money.format(account.initialBalanceCents)} · 点击编辑",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Money.format(item.balanceCents),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (item.balanceCents < 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onToggleArchive,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(if (archived) "启用" else "停用", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun AccountEditDialog(
    initial: AccountEntity?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, emoji: String, initialBalanceCents: Long) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var emoji by remember { mutableStateOf(initial?.emoji ?: "💳") }
    var balanceText by remember {
        mutableStateOf(initial?.let { Money.centsToInput(it.initialBalanceCents) } ?: "0")
    }
    var nameError by remember { mutableStateOf<String?>(null) }
    var balanceError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加账户" else "编辑账户") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = { Text("账户名称") },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = {
                        balanceText = it
                        balanceError = null
                    },
                    label = { Text("初始余额（可为负）") },
                    prefix = { Text("¥") },
                    singleLine = true,
                    isError = balanceError != null,
                    supportingText = balanceError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("图标", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                EmojiPickerRow(selected = emoji, onSelect = { emoji = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = name.trim()
                val balance = Money.parseDecimalToCents(balanceText.ifBlank { "0" }, allowNegative = true)
                when {
                    clean.isEmpty() -> nameError = "账户名称不能为空"
                    clean.length > 10 -> nameError = "账户名称最多 10 个字"
                    balance == null -> balanceError = "金额格式不正确，最多两位小数"
                    else -> onConfirm(clean, emoji, balance)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

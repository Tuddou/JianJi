package com.zh.jianji.ui.categories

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.components.BackTopBar
import com.zh.jianji.ui.components.COLOR_OPTIONS
import com.zh.jianji.ui.components.ColorPickerRow
import com.zh.jianji.ui.components.ConfirmDialog
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.EmojiPickerRow
import com.zh.jianji.ui.components.PillTabs
import com.zh.jianji.ui.components.parseHexColor
import com.zh.jianji.ui.rememberContainer

@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: CategoriesViewModel = viewModel(factory = viewModelFactory {
        initializer {
            CategoriesViewModel(container.categoryRepository, container.transactionRepository)
        }
    })
    val state by vm.ui.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CategoryEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short) }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { BackTopBar(title = "分类管理", onBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = null
                    showDialog = true
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("添加分类") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillTabs(
                labels = listOf("支出分类", "收入分类"),
                selectedIndex = if (state.type == TxType.INCOME) 1 else 0,
                onSelect = { vm.setType(if (it == 1) TxType.INCOME else TxType.EXPENSE) }
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.items, key = { it.id }) { category ->
                    val usageCount = state.usage[category.id] ?: 0
                    CategoryRow(
                        category = category,
                        usageCount = usageCount,
                        onClick = {
                            editing = category
                            showDialog = true
                        },
                        onToggleArchive = { vm.setArchived(category, !category.archived) },
                        onDelete = {
                            if (!category.isBuiltIn && usageCount == 0) {
                                deleteTarget = category
                            } else {
                                vm.delete(category)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showDialog) {
        CategoryEditDialog(
            type = state.type,
            initial = editing,
            onDismiss = { showDialog = false },
            onConfirm = { name, emoji, colorHex ->
                val target = editing
                if (target == null) {
                    vm.add(name, emoji, colorHex)
                } else {
                    vm.update(target, name, emoji, colorHex)
                }
                showDialog = false
            }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除「${target.name}」？",
            text = "该分类没有被任何账单使用，删除后无法恢复。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.delete(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun CategoryRow(
    category: CategoryEntity,
    usageCount: Int,
    onClick: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = parseHexColor(category.colorHex)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmojiBadge(
                emoji = category.emoji,
                background = accent.copy(alpha = if (category.archived) 0.08f else 0.16f),
                size = 42.dp,
                fontSize = 20.sp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        category.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (category.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    if (category.isBuiltIn) TagBadge("内置")
                    if (category.archived) TagBadge("已停用")
                }
                Text(
                    if (usageCount > 0) "已用于 $usageCount 笔账单 · 点击编辑" else "暂未使用 · 点击编辑",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onToggleArchive,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(if (category.archived) "启用" else "停用", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除分类",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun TagBadge(text: String) {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CategoryEditDialog(
    type: TxType,
    initial: CategoryEntity?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, emoji: String, colorHex: String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var emoji by remember { mutableStateOf(initial?.emoji ?: "📦") }
    var colorHex by remember { mutableStateOf(initial?.colorHex ?: COLOR_OPTIONS.first()) }
    var nameError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加${if (type == TxType.EXPENSE) "支出" else "收入"}分类" else "编辑分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = { Text("分类名称（最多 8 个字）") },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("图标", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                EmojiPickerRow(selected = emoji, onSelect = { emoji = it })
                Text("颜色", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ColorPickerRow(selected = colorHex, onSelect = { colorHex = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = name.trim()
                when {
                    clean.isEmpty() -> nameError = "分类名称不能为空"
                    clean.length > 8 -> nameError = "分类名称最多 8 个字"
                    else -> onConfirm(clean, emoji, colorHex)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

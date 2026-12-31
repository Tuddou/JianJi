package com.zh.jianji.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.util.DateUtils

/** 分类编辑可选图标。 */
val EMOJI_OPTIONS = listOf(
    "🍜", "🍔", "🥤", "🛒", "🚌", "🚇", "⛽", "🏠",
    "💡", "📱", "👕", "💄", "🎮", "🎬", "🎵", "📚",
    "💊", "🏥", "🎁", "🧧", "💰", "💼", "📈", "✨",
    "🐱", "🐶", "✈️", "🏋️", "☕", "🍎", "🎓", "🔧"
)

/** 分类与账户编辑可选颜色。 */
val COLOR_OPTIONS = listOf(
    "#E06C4F", "#E09F4F", "#D9A441", "#2F8F6B", "#2F7D6D", "#4A90D9",
    "#5B6E86", "#8B6FD9", "#D977B8", "#E05D6F", "#7A8B99", "#8D8D8D"
)

/** 五列分类宫格，白色圆角卡片承载；选中项用分类颜色描边和浅色底高亮。 */
@Composable
fun CategoryGrid(
    categories: List<CategoryEntity>,
    selectedId: String?,
    onSelect: (CategoryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        if (categories.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    "暂无可用分类\n可到「我的 - 分类管理」添加或启用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(categories, key = { it.id }) { category ->
                    val selected = category.id == selectedId
                    val accent = parseHexColor(category.colorHex)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) accent.copy(alpha = 0.10f) else Color.Transparent)
                            .clickable { onSelect(category) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) accent.copy(alpha = 0.22f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .then(if (selected) Modifier.border(2.dp, accent, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(category.emoji, fontSize = 20.sp, lineHeight = 20.sp)
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            category.name,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountSelectorBox(
    label: String,
    account: AccountEntity?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (account != null) {
                    EmojiBadge(account.emoji, MaterialTheme.colorScheme.primaryContainer, size = 30.dp, fontSize = 15.sp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    account?.name ?: "请选择",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 转账模式下的“从账户 → 到账户”选择卡片。 */
@Composable
fun TransferAccountsCard(
    accounts: List<AccountEntity>,
    fromId: String?,
    toId: String?,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountSelectorBox(
                label = "从账户（转出）",
                account = accounts.firstOrNull { it.id == fromId },
                onClick = onPickFrom,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Text("→", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AccountSelectorBox(
                label = "到账户（转入）",
                account = accounts.firstOrNull { it.id == toId },
                onClick = onPickTo,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (accounts.size < 2) "至少需要两个可用账户才能转账" else "转账只在账户之间移动资金，不计入收支统计和预算",
            style = MaterialTheme.typography.bodySmall,
            color = if (accounts.size < 2) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

/** 底部弹出的账户选择列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountPickerSheet(
    title: String,
    accounts: List<AccountEntity>,
    selectedId: String?,
    onSelect: (AccountEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(accounts, key = { it.id }) { account ->
                    val selected = account.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else Color.Transparent
                            )
                            .clickable { onSelect(account) }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EmojiBadge(account.emoji, MaterialTheme.colorScheme.primaryContainer, size = 38.dp, fontSize = 17.sp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            account.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/** 日期选择弹窗，回调的是 Material3 DatePicker 的 UTC 零点毫秒，由调用方用 DateUtils.fromPickerMillis 转换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDatePickerDialog(
    initialMillis: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = DateUtils.toPickerMillis(initialMillis))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = state.selectedDateMillis
                if (picked != null) onConfirm(picked) else onDismiss()
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    ) {
        DatePicker(state = state, showModeToggle = false)
    }
}

/** 分类/账户编辑弹窗里的 emoji 选择行。 */
@Composable
fun EmojiPickerRow(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = remember(selected) {
        if (selected.isNotBlank() && selected !in EMOJI_OPTIONS) listOf(selected) + EMOJI_OPTIONS else EMOJI_OPTIONS
    }
    LazyRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it }) { emoji ->
            val isSelected = emoji == selected
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                    .then(if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                    .clickable { onSelect(emoji) },
                contentAlignment = Alignment.Center
            ) {
                Text(emoji, fontSize = 20.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** 分类编辑弹窗里的颜色选择行。 */
@Composable
fun ColorPickerRow(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(COLOR_OPTIONS, key = { it }) { hex ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .then(if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .padding(if (isSelected) 4.dp else 2.dp)
                    .clip(CircleShape)
                    .background(parseHexColor(hex))
                    .clickable { onSelect(hex) }
            )
        }
    }
}

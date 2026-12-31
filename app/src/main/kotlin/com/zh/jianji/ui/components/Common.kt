package com.zh.jianji.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zh.jianji.data.db.TxType
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.DateUtils
import com.zh.jianji.util.Money
import java.time.YearMonth

/** 把 "#RRGGBB" 解析成 Compose 颜色，格式错误时用灰色兜底。 */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF8D8D8D)): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

@Composable
fun txTypeColor(type: TxType): Color = when (type) {
    TxType.EXPENSE -> MaterialTheme.jianJiColors.expense
    TxType.INCOME -> MaterialTheme.jianJiColors.income
    TxType.TRANSFER -> MaterialTheme.jianJiColors.transfer
}

fun txTypeLabel(type: TxType): String = when (type) {
    TxType.EXPENSE -> "支出"
    TxType.INCOME -> "收入"
    TxType.TRANSFER -> "转账"
}

/** 圆形 emoji 徽标，用于分类、账户、账单行。 */
@Composable
fun EmojiBadge(
    emoji: String,
    background: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    fontSize: TextUnit = 19.sp
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(emoji, fontSize = fontSize, lineHeight = fontSize, maxLines = 1)
    }
}

/** 月份切换条：左右切月，中间显示 "YYYY年M月"，点击中间可回到本月。 */
@Composable
fun MonthSwitcher(
    month: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    canGoNext: Boolean = true,
    onBackToCurrent: (() -> Unit)? = null
) {
    val current = YearMonth.now()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月")
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = month != current && onBackToCurrent != null) { onBackToCurrent?.invoke() }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(DateUtils.formatMonthTitle(month), style = MaterialTheme.typography.titleMedium)
            if (month != current && onBackToCurrent != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "回本月",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        IconButton(onClick = onNext, enabled = canGoNext) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = "下个月",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canGoNext) 1f else 0.3f)
            )
        }
    }
}

/** 胶囊分段切换：首页（支出/收入/转账）、统计（支出/收入）、分类管理（支出/收入）共用。 */
@Composable
fun PillTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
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

/** 可点击的圆角小胶囊（账户/日期/备注）。 */
@Composable
fun MetaChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingEmoji: String? = null,
    active: Boolean = false
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingEmoji != null) Text(leadingEmoji, fontSize = 13.sp)
            if (leadingIcon != null) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 大号金额展示（等宽数字）。 */
@Composable
fun AmountDisplay(input: String, type: TxType, modifier: Modifier = Modifier) {
    val color = txTypeColor(type)
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            "¥",
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(bottom = 5.dp, end = 4.dp)
        )
        Text(
            input,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 底部数字键盘：1-9、小数点、0、00、退格、清空，右下角为跨两行的保存按钮。 */
@Composable
fun Keypad(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveLabel: String = "保存"
) {
    val keyStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    val clearStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            KeyCell(Modifier.weight(1f), onClick = { onKey("1") }) { Text("1", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = { onKey("2") }) { Text("2", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = { onKey("3") }) { Text("3", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = onBackspace, function = true) {
                Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "退格", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            KeyCell(Modifier.weight(1f), onClick = { onKey("4") }) { Text("4", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = { onKey("5") }) { Text("5", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = { onKey("6") }) { Text("6", style = keyStyle) }
            KeyCell(Modifier.weight(1f), onClick = { onKey("C") }, function = true) { Text("清空", style = clearStyle) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    KeyCell(Modifier.weight(1f), onClick = { onKey("7") }) { Text("7", style = keyStyle) }
                    KeyCell(Modifier.weight(1f), onClick = { onKey("8") }) { Text("8", style = keyStyle) }
                    KeyCell(Modifier.weight(1f), onClick = { onKey("9") }) { Text("9", style = keyStyle) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    KeyCell(Modifier.weight(1f), onClick = { onKey(".") }) { Text(".", style = keyStyle) }
                    KeyCell(Modifier.weight(1f), onClick = { onKey("0") }) { Text("0", style = keyStyle) }
                    KeyCell(Modifier.weight(1f), onClick = { onKey("00") }) { Text("00", style = keyStyle) }
                }
            }
            KeypadSaveButton(
                label = saveLabel,
                onClick = onSave,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun KeyCell(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    function: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (function) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        shadowElevation = if (function) 0.dp else 1.dp
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/** 键盘右下角的渐变保存键，跨两行高度。 */
@Composable
private fun KeypadSaveButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val hero = MaterialTheme.jianJiColors
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(hero.heroStart, hero.heroEnd)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = hero.onHero, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** 渐变主卡片：页面顶部重点信息卡（首页概览、预算总览、账户总览等）共用。 */
@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val hero = MaterialTheme.jianJiColors
    val shape = RoundedCornerShape(24.dp)
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(Brush.linearGradient(listOf(hero.heroStart, hero.heroEnd)))
    Box(modifier = if (onClick != null) base.clickable(onClick = onClick) else base) {
        // 右上角与底部的两枚半透明光斑，给纯色渐变增加一点层次
        Box(
            Modifier.matchParentSize().drawBehind {
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = size.minDimension * 0.62f,
                    center = Offset(size.width * 0.98f, size.height * 0.02f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = size.minDimension * 0.38f,
                    center = Offset(size.width * 0.7f, size.height * 1.05f)
                )
            }
        )
        content()
    }
}

/** 空状态占位。 */
@Composable
fun EmptyState(
    emoji: String,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Text(emoji, fontSize = 34.sp, lineHeight = 34.sp)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** 二次确认弹窗（删除账单、删除分类、导入覆盖等）。 */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = "确定",
    dismissLabel: String = "取消",
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } }
    )
}

/** 二次页面通用顶栏：返回 + 标题 + 可选操作。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}

/** 金额输入弹窗（预算金额、初始余额等），确认时回调解析后的“分”。 */
@Composable
fun AmountInputDialog(
    title: String,
    initialInput: String,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = "确定",
    allowNegative: Boolean = false,
    hint: String? = null
) {
    var text by remember { mutableStateOf(initialInput) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hint.isNullOrBlank()) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    singleLine = true,
                    label = { Text(if (allowNegative) "金额（可为负）" else "金额") },
                    prefix = { Text("¥") },
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = error?.let { { Text(it) } }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = Money.parseDecimalToCents(text, allowNegative = allowNegative)
                if (cents == null || (!allowNegative && cents <= 0L)) {
                    error = if (allowNegative) "金额格式不正确，最多两位小数" else "金额格式不正确，请输入大于 0 的数字"
                } else {
                    onConfirm(cents)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 备注编辑弹窗。 */
@Composable
fun NoteEditDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("备注") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 40) text = it },
                singleLine = true,
                placeholder = { Text("写点备注（最多 40 字）") },
                supportingText = { Text("${text.length}/40") }
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

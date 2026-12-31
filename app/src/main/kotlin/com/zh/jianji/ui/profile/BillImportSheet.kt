package com.zh.jianji.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zh.jianji.data.billimport.BillImportPreview
import com.zh.jianji.data.billimport.BillImportSession
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.parseHexColor
import com.zh.jianji.ui.theme.jianJiColors
import com.zh.jianji.util.Money
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 账单文件大小上限：20 MiB。 */
internal const val MAX_BILL_FILE_BYTES = 20 * 1024 * 1024

/** 读取账单文件字节（上限 20 MiB）；超出抛 IllegalArgumentException("文件过大，无法导入")。 */
internal fun readBillBytes(stream: InputStream): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > MAX_BILL_FILE_BYTES) throw IllegalArgumentException("文件过大，无法导入")
    }
    return out.toByteArray()
}

/** 导入预览弹窗的界面状态。 */
data class BillImportUiState(
    val session: BillImportSession,
    val preview: BillImportPreview,
    val submitting: Boolean = false
)

/** 导入预览底部弹窗：汇总、分类分布、跳过统计、目标账户与确认按钮。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillImportSheet(
    state: BillImportUiState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val preview = state.preview
    val extra = MaterialTheme.jianJiColors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!state.submitting) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 标题与交易时间范围
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${preview.platform.displayName}账单导入", style = MaterialTheme.typography.titleLarge)
                formatFileRange(preview.rangeStart, preview.rangeEnd)?.let { range ->
                    Text(
                        "交易范围 $range",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 汇总卡
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("将导入 ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${preview.importCount}",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(" 笔", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "支出 ${preview.expenseCount} 笔 ${Money.format(preview.expenseCents)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = extra.expense
                        )
                        Text(
                            "收入 ${preview.incomeCount} 笔 ${Money.format(preview.incomeCents)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = extra.income
                        )
                    }
                    if (preview.transferCount > 0) {
                        Text(
                            "转账 ${preview.transferCount} 笔 ${Money.format(preview.transferCents)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = extra.transfer
                        )
                    }
                }
            }

            // 分类分布（按金额降序）
            if (preview.categoryRows.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("分类分布", style = MaterialTheme.typography.titleSmall)
                    preview.categoryRows.forEach { row ->
                        val color = parseHexColor(row.colorHex)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EmojiBadge(row.emoji, color.copy(alpha = 0.16f), size = 28.dp, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(row.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                "${row.count} 笔",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                Money.format(row.cents),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }

            // 跳过统计（仅非零项）
            if (preview.skipped.isNotEmpty()) {
                Text(
                    "跳过：" + preview.skipped.joinToString(" · ") { "${it.reason.label} ${it.count} 笔" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 目标账户
            Text(
                "将记入「${preview.account.name}」账户" + if (preview.account.willCreate) "（将自动创建）" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (preview.transferCount > 0) {
                val contactHint = if (preview.contactAccount.willCreate) "（将自动创建）" else ""
                Text(
                    "转账（含红包）将记入「${preview.contactAccount.name}」账户$contactHint，不计入收支统计",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 底部按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !state.submitting,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = onConfirm,
                    enabled = preview.importCount > 0 && !state.submitting,
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (state.submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        when {
                            state.submitting -> "正在导入…"
                            preview.importCount > 0 -> "确认导入 ${preview.importCount} 笔"
                            else -> "没有可导入的新账单"
                        }
                    )
                }
            }
        }
    }
}

/** 交易时间范围展示为 "yyyy-MM-dd ~ yyyy-MM-dd"，任一缺失返回 null。 */
private fun formatFileRange(start: Long?, end: Long?): String? {
    if (start == null || end == null) return null
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val s = Instant.ofEpochMilli(start).atZone(zone).format(formatter)
    val e = Instant.ofEpochMilli(end).atZone(zone).format(formatter)
    return "$s ~ $e"
}

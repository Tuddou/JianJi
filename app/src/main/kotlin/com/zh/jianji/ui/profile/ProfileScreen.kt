package com.zh.jianji.ui.profile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zh.jianji.data.backup.ImportResult
import com.zh.jianji.data.billimport.BillImportPrepareResult
import com.zh.jianji.data.repo.ThemeMode
import com.zh.jianji.ui.components.ConfirmDialog
import com.zh.jianji.ui.components.HeroCard
import com.zh.jianji.ui.rememberContainer
import com.zh.jianji.ui.theme.jianJiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun ProfileScreen(
    onOpenBudget: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenCategories: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = rememberContainer()
    val vm: ProfileViewModel = viewModel(factory = viewModelFactory {
        initializer {
            ProfileViewModel(container.backupRepository, container.settingsRepository, container.billImportRepository)
        }
    })
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingImportRaw by remember { mutableStateOf<String?>(null) }
    var billImport by remember { mutableStateOf<BillImportUiState?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val json = vm.exportJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入文件")
                    }
                }
                toast(if (result.isSuccess) "已导出备份文件" else "导出失败：${result.exceptionOrNull()?.message ?: "未知错误"}")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }
                }.getOrNull()
                if (raw.isNullOrBlank()) {
                    toast("读取文件失败或文件为空")
                } else {
                    pendingImportRaw = raw
                }
            }
        }
    }

    // 选择并解析账单文件：读取字节（IO 线程，上限 20 MiB）→ 解析与查重 → 弹出预览
    val billImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val readResult = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { readBillBytes(it) }
                    }
                }
                val bytes = readResult.getOrNull()
                if (bytes == null || bytes.isEmpty()) {
                    val oversize = readResult.exceptionOrNull()?.message == "文件过大，无法导入"
                    toast(if (oversize) "文件过大，无法导入" else "读取文件失败或文件为空")
                } else {
                    when (val prepared = withContext(Dispatchers.IO) { vm.prepareBillImport(bytes) }) {
                        is BillImportPrepareResult.Failure -> toast(prepared.message)
                        is BillImportPrepareResult.Ready -> billImport = BillImportUiState(
                            session = prepared.session,
                            scope = prepared.defaultScope,
                            preview = prepared.preview
                        )
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Text("我的", style = MaterialTheme.typography.headlineSmall)
        }

        item(key = "brand") {
            val hero = MaterialTheme.jianJiColors
            HeroCard {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("📒", fontSize = 26.sp, lineHeight = 26.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("简记", style = MaterialTheme.typography.titleLarge, color = hero.onHero)
                        Text(
                            "本地生活记账本 · v1.0.0 原型",
                            style = MaterialTheme.typography.bodySmall,
                            color = hero.onHero.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        item(key = "data") {
            SectionCard {
                SettingRow(
                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                    title = "导入微信/支付宝账单",
                    subtitle = "选择微信 xlsx 或支付宝 csv 账单，自动分类去重",
                    onClick = { billImportLauncher.launch(arrayOf("*/*")) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 14.dp))
                SettingRow(
                    icon = Icons.Rounded.FileUpload,
                    title = "导出备份",
                    subtitle = "把全部数据保存为 JSON 文件，换机或重装前先导出",
                    onClick = {
                        val name = "jianji-backup-${LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)}.json"
                        exportLauncher.launch(name)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 14.dp))
                SettingRow(
                    icon = Icons.Rounded.FileDownload,
                    title = "导入备份",
                    subtitle = "从 JSON 文件恢复，会整体覆盖当前数据",
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                )
                Text(
                    "当前版本数据只保存在手机本地，卸载 App 会清空数据，请定期导出备份。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        item(key = "manage") {
            SectionCard {
                SettingRow(icon = Icons.Rounded.Savings, title = "预算设置", onClick = onOpenBudget)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 14.dp))
                SettingRow(icon = Icons.Rounded.AccountBalanceWallet, title = "账户管理", onClick = onOpenAccounts)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 14.dp))
                SettingRow(icon = Icons.Rounded.Category, title = "分类管理", onClick = onOpenCategories)
            }
        }

        item(key = "theme") {
            SectionCard {
                Text(
                    "外观",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp)
                )
                ThemeOptionRow("跟随系统", ThemeMode.SYSTEM, themeMode, vm::setThemeMode)
                ThemeOptionRow("浅色", ThemeMode.LIGHT, themeMode, vm::setThemeMode)
                ThemeOptionRow("深色", ThemeMode.DARK, themeMode, vm::setThemeMode)
            }
        }

        item(key = "about") {
            SectionCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("关于简记", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("简记 v1.0.0 原型", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        "原生 Android · Kotlin + Jetpack Compose + Room\n当前版本不联网、无广告，数据仅保存在本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    pendingImportRaw?.let { raw ->
        ConfirmDialog(
            title = "导入并覆盖当前数据？",
            text = "导入会用备份文件里的账单、分类、账户和预算整体替换当前数据，当前数据将无法恢复。",
            confirmLabel = "导入并覆盖",
            destructive = true,
            onConfirm = {
                pendingImportRaw = null
                scope.launch {
                    when (val result = vm.importJson(raw)) {
                        is ImportResult.Success -> toast(
                            "导入成功：${result.transactions} 笔账单、${result.categories} 个分类、${result.accounts} 个账户、${result.budgets} 条预算"
                        )
                        is ImportResult.Failure -> toast("导入失败：${result.message}")
                    }
                }
            },
            onDismiss = { pendingImportRaw = null }
        )
    }

    billImport?.let { state ->
        BillImportSheet(
            state = state,
            onScopeChange = { newScope ->
                billImport = state.copy(scope = newScope, preview = vm.previewBillImport(state.session, newScope))
            },
            onConfirm = {
                val current = billImport
                if (current != null && !current.submitting) {
                    billImport = current.copy(submitting = true)
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) { vm.commitBillImport(current.session, current.scope) }
                        }
                        result.onSuccess { outcome ->
                            billImport = null
                            val duplicateText = if (outcome.duplicateCount > 0) "，跳过重复 ${outcome.duplicateCount} 笔" else ""
                            toast("已导入 ${outcome.insertedCount} 笔账单$duplicateText")
                        }.onFailure { error ->
                            billImport = current.copy(submitting = false)
                            toast("导入失败：${error.message ?: "未知错误"}")
                        }
                    }
                }
            },
            onDismiss = { billImport = null }
        )
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 图标放在柔和的圆形底色里，比裸图标更有层次
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun ThemeOptionRow(
    label: String,
    mode: ThemeMode,
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(mode) }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = current == mode, onClick = { onSelect(mode) })
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

# 简记 · 微信/支付宝账单导入 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在「我的」页新增账单导入入口：用户选择微信 xlsx / 支付宝 csv（或 zip 压缩包）账单后，自动完成解析 → 过滤 → 归类 → 去重 → 预览确认 → 事务批量写入，重复导入同一份或范围重叠的账单不会产生重复数据。

**Architecture:** 新增纯 Kotlin 包 `com.zh.jianji.data.billimport`：自研最小 xlsx / csv 读取器与平台解析器产出统一 `BillRecord`；纯函数 `CategoryClassifier` / `BillImportPlanner` 计算归类、跳过、范围与去重；`BillImportRepository` 组装会话、生成预览并在单事务内写入；`TransactionEntity` 新增 `importRef` 去重键，Room 数据库 `1 → 2` 迁移；「我的」页新增入口行与 `ModalBottomSheet` 预览弹窗。

**Tech Stack:** Kotlin 2.3.20、Jetpack Compose（Material 3，BOM 2026.03.01）、Room 2.8.5（KSP）、DataStore、kotlinx.serialization-json 1.10.0、JUnit 4.13.2、kotlinx-coroutines-test；minSdk 26 / compileSdk 37 / Java 17（`JAVA_HOME="/c/Program Files/Java/jdk-17"`）。

**Spec:** `docs/superpowers/specs/2026-12-31-bill-import-design.md`（已评审通过，执行前请通读；本计划按该规格逐条落地）

## Global Constraints

- 全程中文沟通；所有新建/修改的代码文件必须带中文注释（类、对象、函数用 KDoc 或单行注释说明意图）。
- 不引入任何新的第三方依赖：xlsx 用 `java.util.zip` + `javax.xml.parsers.DocumentBuilderFactory` 自研读取（关闭 DOCTYPE / 外部实体防 XXE）；CSV 自研引号感知状态机；金额解析复用 `com.zh.jianji.util.Money.parseDecimalToCents(cleaned, allowNegative = false)`。
- `com.zh.jianji.data.billimport` 包内除 `BillImportRepository` 依赖 Room 外均为纯 Kotlin/JVM 代码，禁止依赖 Android 框架类，保证 JVM 单测直接运行。
- 测试只用现有依赖 `junit:junit` 与 `kotlinx-coroutines-test`；无 androidTest、无 mockito/robolectric；不新增测试依赖。
- 规则以 spec 为准：跳过优先级（无效记录 → 不计收支 → 关闭或已退款 → 零金额 → 空单号 → 非本月 → 重复）；`importRef` 格式 `wechat:<交易单号>` / `alipay:<交易订单号>`；备注 `交易对方 · 商品/商品说明`（空或 `/` 忽略，超 80 字截断为前 79 字 + `…`）。
- 界面文案逐字一致：`导入微信/支付宝账单`、`选择微信 xlsx 或支付宝 csv 账单，自动分类去重`、`{微信|支付宝}账单导入`、`文件范围 {yyyy-MM-dd} ~ {yyyy-MM-dd}`、`本月账单`、`最近三月账单`、`确认导入 N 笔`、`没有可导入的新账单`、`将记入「X」账户`、`（将自动创建）`、`正在导入…`、`已导入 N 笔账单`、`，跳过重复 M 笔`、`文件过大，无法导入`、`读取文件失败或文件为空`、`压缩包里没有找到账单文件（xlsx / csv）`、`无法识别该文件：请选择微信支付或支付宝导出的原始账单文件（xlsx / csv / zip）`。
- Room `AppDatabase` 版本 `1 → 2`；`BackupFile.schemaVersion` 保持 `1`，`BackupValidator` 不改。
- 构建/测试命令（Git Bash，工作目录 `D:\workSpace\Project\JianJi`）：`JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --console=plain`（全量约 30 秒）；单类可加 `--tests "com.zh.jianji.data.billimport.XxxTest"`。
- 本仓库当前按用户指示不自动创建 git 提交：每个任务以「测试/构建通过」为完成标准，不执行 `git commit`（如需提交须先征得用户同意）。

## 文件结构总览

新增主代码（`app/src/main/kotlin/com/zh/jianji/`）：

- `data/billimport/BillModels.kt` — 枚举与数据模型（`BillPlatform`、`BillDirection`、`ImportScope`、`SkipReason`、`CategorySlot`、`BillRecord`、`ParsedBill`、`ParseResult`、`PlannedImport`、`ImportPlan`、预览/会话/结果模型）
- `data/billimport/ExcelDate.kt` — Excel 序列值与文本时间 → 本地时区毫秒
- `data/billimport/CsvReader.kt` — 编码探测（UTF-8 BOM / 严格 UTF-8 / GB18030）+ CSV 状态机
- `data/billimport/ZipSupport.kt` — zip 解包（单条目 20 MiB、总 40 MiB 上限），xlsx 读取与压缩包解包共用
- `data/billimport/XlsxReader.kt` — 最小 xlsx 读取（sharedStrings / inlineStr / 数值 / 稀疏列）
- `data/billimport/WechatBillParser.kt` — 微信表头定位、字段映射
- `data/billimport/AlipayBillParser.kt` — 支付宝表头定位、字段映射
- `data/billimport/BillImportParser.kt` — 入口：金额解析、zip/xlsx/csv 判断、压缩包解包、范围提取、平台识别分派
- `data/billimport/CategoryClassifier.kt` — 关键词 + 支付宝分类 + 平台类型规则归类
- `data/billimport/BillImportPlanner.kt` — 纯函数计划（过滤/范围/去重/备注/汇总）
- `data/billimport/BillImportRepository.kt` — `CategoryResolver`、`ResolvedCategory`、`BillImportRepository`（prepare / preview / commit）
- `ui/profile/BillImportSheet.kt` — 预览弹窗、`BillImportUiState`、`readBillBytes`

修改的现有文件：

- `data/db/Entities.kt`（`TransactionEntity.importRef` + 索引）
- `data/db/AppDatabase.kt`（version 2 + `MIGRATION_1_2` + `addMigrations`）
- `data/db/Daos.kt`（`TransactionDao.getAllImportRefs()`、`AccountDao.getAnyById()`）
- `data/db/DefaultData.kt`（`DefaultData.Keys` + `otherCategory()`）
- `di/AppContainer.kt`（`billImportRepository`）
- `ui/profile/ProfileViewModel.kt`（三方法）
- `ui/profile/ProfileScreen.kt`（入口行、文件选择器、弹窗状态）

新增测试（`app/src/test/kotlin/com/zh/jianji/`）：

- `data/db/DefaultDataKeysTest.kt`
- `data/billimport/BillImportBackupCompatTest.kt`
- `data/billimport/ExcelDateTest.kt`
- `data/billimport/CsvReaderTest.kt`
- `data/billimport/XlsxReaderTest.kt`
- `data/billimport/BillTestSupport.kt`（测试辅助：构造最小 xlsx / zip / 账单行）
- `data/billimport/BillImportParserTest.kt`
- `data/billimport/CategoryClassifierTest.kt`
- `data/billimport/BillImportPlannerTest.kt`
- `data/billimport/CategoryResolverTest.kt`

---

### Task 1: 数据层基础 —— importRef、Room v2 迁移、DAO、DefaultData.Keys

**Files:**
- Modify: `app/src/main/kotlin/com/zh/jianji/data/db/Entities.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/data/db/AppDatabase.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/data/db/Daos.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/data/db/DefaultData.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/db/DefaultDataKeysTest.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportBackupCompatTest.kt`

**Interfaces:**
- Consumes: 现有 `TransactionEntity`、`AppDatabase.create(context)`、`TransactionDao`、`AccountDao`、`DefaultData.categories/accounts`、`BackupFile`（`data/backup/BackupModels.kt`，`schemaVersion = 1`）。
- Produces:
  - `TransactionEntity.importRef: String? = null`（末尾字段，`@Serializable` 带默认值）
  - `AppDatabase.MIGRATION_1_2`（`Migration(1, 2)`），`AppDatabase.create(context)` 内部 `.addMigrations(MIGRATION_1_2)`
  - `TransactionDao.getAllImportRefs(): List<String>`（suspend）
  - `AccountDao.getAnyById(id: String): AccountEntity?`（suspend）
  - `DefaultData.Keys` 常量（`EXPENSE_FOOD` … `ACCOUNT_CASH`）
  - `DefaultData.otherCategory(type: TxType, sortOrder: Int, now: Long): CategoryEntity`

- [ ] **Step 1: 写失败测试**

创建 `app/src/test/kotlin/com/zh/jianji/data/db/DefaultDataKeysTest.kt`：

```kotlin
package com.zh.jianji.data.db

import com.zh.jianji.util.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置稳定键与「其他」分类重建逻辑的单元测试。 */
class DefaultDataKeysTest {
    @Test
    fun categoriesAndAccounts_useStableKeys() {
        val categories = DefaultData.categories(1L)
        val food = categories.first { it.id == Ids.stable(DefaultData.Keys.EXPENSE_FOOD) }
        assertEquals("餐饮", food.name)
        assertEquals(TxType.EXPENSE, food.type)
        val incomeOther = categories.first { it.id == Ids.stable(DefaultData.Keys.INCOME_OTHER) }
        assertEquals("其他", incomeOther.name)
        assertEquals(TxType.INCOME, incomeOther.type)

        val accounts = DefaultData.accounts(1L)
        assertEquals("微信", accounts.first { it.id == Ids.stable(DefaultData.Keys.ACCOUNT_WECHAT) }.name)
        assertEquals("支付宝", accounts.first { it.id == Ids.stable(DefaultData.Keys.ACCOUNT_ALIPAY) }.name)
    }

    @Test
    fun otherCategory_rebuildsBuiltInOther() {
        val expense = DefaultData.otherCategory(TxType.EXPENSE, 99, 5L)
        assertEquals(Ids.stable(DefaultData.Keys.EXPENSE_OTHER), expense.id)
        assertEquals("其他", expense.name)
        assertEquals("📦", expense.emoji)
        assertEquals("#8D8D8D", expense.colorHex)
        assertEquals(99, expense.sortOrder)
        assertTrue(expense.isBuiltIn)
        assertEquals(TxType.EXPENSE, expense.type)

        val income = DefaultData.otherCategory(TxType.INCOME, 7, 5L)
        assertEquals(Ids.stable(DefaultData.Keys.INCOME_OTHER), income.id)
        assertEquals("✨", income.emoji)
        assertEquals(TxType.INCOME, income.type)
    }
}
```

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportBackupCompatTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.data.backup.BackupFile
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份 JSON 与新增 importRef 字段的兼容性测试。 */
class BillImportBackupCompatTest {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun oldBackupWithoutImportRef_decodesToNull() {
        val raw = """{"schemaVersion":1,"exportedAt":1,"appVersion":"1.0.0","transactions":[{"id":"t1","type":"EXPENSE","amountCents":100,"categoryId":"c1","accountId":"a1","note":"","occurredAt":1,"createdAt":1,"updatedAt":1,"deleted":false}],"categories":[],"accounts":[],"budgets":[]}"""
        val file = json.decodeFromString(BackupFile.serializer(), raw)
        val tx = file.transactions.single()
        assertNull(tx.importRef)
        assertEquals("t1", tx.id)
    }

    @Test
    fun backupRoundTrip_keepsImportRef() {
        val tx = TransactionEntity(
            id = "t1",
            type = TxType.EXPENSE,
            amountCents = 1200L,
            categoryId = "c1",
            accountId = "a1",
            note = "美团 · 饭",
            occurredAt = 100L,
            createdAt = 100L,
            updatedAt = 100L,
            importRef = "wechat:4200001"
        )
        val file = BackupFile(
            schemaVersion = 1,
            exportedAt = 1L,
            transactions = listOf(tx)
        )
        val raw = json.encodeToString(BackupFile.serializer(), file)
        assertTrue(raw.contains("\"importRef\": \"wechat:4200001\""))
        val back = json.decodeFromString(BackupFile.serializer(), raw)
        assertEquals("wechat:4200001", back.transactions.single().importRef)
        assertEquals(1, back.schemaVersion)
    }
}
```

- [ ] **Step 2: 运行测试确认失败（编译不通过）**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.db.DefaultDataKeysTest" --tests "com.zh.jianji.data.billimport.BillImportBackupCompatTest" --console=plain`
Expected: FAIL，报 `Unresolved reference: Keys` / `Unresolved reference: otherCategory` / `No parameter with name 'importRef'`。

- [ ] **Step 3: 修改 `Entities.kt`**

把 `TransactionEntity` 的 `@Entity` 与字段改为（新增 `Index("importRef")` 与末尾字段）：

```kotlin
@Entity(
    tableName = "transactions",
    indices = [Index("occurredAt"), Index("categoryId"), Index("accountId"), Index("importRef")]
)
@Serializable
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: TxType,
    val amountCents: Long,
    val categoryId: String? = null,
    val accountId: String,
    val toAccountId: String? = null,
    val note: String = "",
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** 账单导入去重键（wechat:交易单号 / alipay:交易订单号），手工记账为 null。 */
    val importRef: String? = null
)
```

- [ ] **Step 4: 修改 `DefaultData.kt`**

整体替换为（逻辑不变，仅提取 `Keys` 常量并新增 `otherCategory`）：

```kotlin
package com.zh.jianji.data.db

import com.zh.jianji.util.Ids

/** 首次建库时写入的默认分类与默认账户（ID 固定，便于以后多端同步保持一致）。 */
object DefaultData {
    /** 内置分类与账户的稳定键，ID 统一由 Ids.stable(key) 生成。 */
    object Keys {
        const val EXPENSE_FOOD = "cat.expense.food"
        const val EXPENSE_TRANSPORT = "cat.expense.transport"
        const val EXPENSE_SHOPPING = "cat.expense.shopping"
        const val EXPENSE_DAILY = "cat.expense.daily"
        const val EXPENSE_FUN = "cat.expense.fun"
        const val EXPENSE_MEDICAL = "cat.expense.medical"
        const val EXPENSE_STUDY = "cat.expense.study"
        const val EXPENSE_HOME = "cat.expense.home"
        const val EXPENSE_GIFT = "cat.expense.gift"
        const val EXPENSE_OTHER = "cat.expense.other"
        const val INCOME_SALARY = "cat.income.salary"
        const val INCOME_PARTTIME = "cat.income.parttime"
        const val INCOME_BONUS = "cat.income.bonus"
        const val INCOME_INVEST = "cat.income.invest"
        const val INCOME_REDPACKET = "cat.income.redpacket"
        const val INCOME_OTHER = "cat.income.other"
        const val ACCOUNT_WECHAT = "account.wechat"
        const val ACCOUNT_ALIPAY = "account.alipay"
        const val ACCOUNT_BANK = "account.bank"
        const val ACCOUNT_CASH = "account.cash"
    }

    fun categories(now: Long): List<CategoryEntity> = listOf(
        category(Keys.EXPENSE_FOOD, "餐饮", "🍜", "#E06C4F", 1, TxType.EXPENSE, now),
        category(Keys.EXPENSE_TRANSPORT, "交通", "🚌", "#4A90D9", 2, TxType.EXPENSE, now),
        category(Keys.EXPENSE_SHOPPING, "购物", "🛍️", "#D977B8", 3, TxType.EXPENSE, now),
        category(Keys.EXPENSE_DAILY, "日用", "🧻", "#7A8B99", 4, TxType.EXPENSE, now),
        category(Keys.EXPENSE_FUN, "娱乐", "🎮", "#8B6FD9", 5, TxType.EXPENSE, now),
        category(Keys.EXPENSE_MEDICAL, "医疗", "💊", "#E05D6F", 6, TxType.EXPENSE, now),
        category(Keys.EXPENSE_STUDY, "学习", "📚", "#4F8A8B", 7, TxType.EXPENSE, now),
        category(Keys.EXPENSE_HOME, "住房", "🏠", "#B8860B", 8, TxType.EXPENSE, now),
        category(Keys.EXPENSE_GIFT, "人情", "🎁", "#E09F4F", 9, TxType.EXPENSE, now),
        category(Keys.EXPENSE_OTHER, "其他", "📦", "#8D8D8D", 10, TxType.EXPENSE, now),
        category(Keys.INCOME_SALARY, "工资", "💰", "#2F8F6B", 1, TxType.INCOME, now),
        category(Keys.INCOME_PARTTIME, "兼职", "🧑‍💻", "#4A90D9", 2, TxType.INCOME, now),
        category(Keys.INCOME_BONUS, "奖金", "🎉", "#E09F4F", 3, TxType.INCOME, now),
        category(Keys.INCOME_INVEST, "理财", "📈", "#2F7D6D", 4, TxType.INCOME, now),
        category(Keys.INCOME_REDPACKET, "红包", "🧧", "#E06C4F", 5, TxType.INCOME, now),
        category(Keys.INCOME_OTHER, "其他", "✨", "#8D8D8D", 6, TxType.INCOME, now)
    )

    fun accounts(now: Long): List<AccountEntity> = listOf(
        account(Keys.ACCOUNT_WECHAT, "微信", "💚", 1, now),
        account(Keys.ACCOUNT_ALIPAY, "支付宝", "💙", 2, now),
        account(Keys.ACCOUNT_BANK, "银行卡", "💳", 3, now),
        account(Keys.ACCOUNT_CASH, "现金", "💵", 4, now)
    )

    /** 重建某个收支类型的内置「其他」分类（该类型分类全部被删时的写入兜底）。 */
    fun otherCategory(type: TxType, sortOrder: Int, now: Long): CategoryEntity =
        if (type == TxType.EXPENSE) {
            category(Keys.EXPENSE_OTHER, "其他", "📦", "#8D8D8D", sortOrder, TxType.EXPENSE, now)
        } else {
            category(Keys.INCOME_OTHER, "其他", "✨", "#8D8D8D", sortOrder, TxType.INCOME, now)
        }

    private fun category(
        idKey: String,
        name: String,
        emoji: String,
        colorHex: String,
        sortOrder: Int,
        type: TxType,
        now: Long
    ) = CategoryEntity(
        id = Ids.stable(idKey),
        name = name,
        type = type,
        emoji = emoji,
        colorHex = colorHex,
        sortOrder = sortOrder,
        isBuiltIn = true,
        archived = false,
        createdAt = now,
        updatedAt = now,
        deleted = false
    )

    private fun account(idKey: String, name: String, emoji: String, sortOrder: Int, now: Long) =
        AccountEntity(
            id = Ids.stable(idKey),
            name = name,
            emoji = emoji,
            initialBalanceCents = 0,
            sortOrder = sortOrder,
            archived = false,
            createdAt = now,
            updatedAt = now,
            deleted = false
        )
}
```

- [ ] **Step 5: 修改 `AppDatabase.kt`**

引入 `androidx.room.migration.Migration` 与 `androidx.sqlite.db.SupportSQLiteDatabase`，`version` 改为 `2`，`companion object` 改为：

```kotlin
@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        BudgetEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun accountDao(): AccountDao
    abstract fun budgetDao(): BudgetDao

    companion object {
        /** 1 → 2：账单表新增导入去重键 importRef 及其索引，保留全部既有数据。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN importRef TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_importRef ON transactions(importRef)")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "jianji.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
```

- [ ] **Step 6: 修改 `Daos.kt`**

在 `TransactionDao` 中 `getActiveForBackup()` 下方新增：

```kotlin
    /** 全部导入去重键（不过滤已软删除账单：删掉的导入记录不允许再次导入）。 */
    @Query("SELECT importRef FROM transactions WHERE importRef IS NOT NULL")
    suspend fun getAllImportRefs(): List<String>
```

在 `AccountDao` 中 `getActiveForBackup()` 下方新增：

```kotlin
    /** 按 ID 查询账户（不过滤软删除，供账单导入恢复或重建平台默认账户）。 */
    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAnyById(id: String): AccountEntity?
```

- [ ] **Step 7: 运行测试确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.db.DefaultDataKeysTest" --tests "com.zh.jianji.data.billimport.BillImportBackupCompatTest" --console=plain`
Expected: PASS（KSP 重新生成 Room 代码与迁移校验无报错）。

---

### Task 2: 账单模型与读取工具 —— BillModels、ExcelDate、CsvReader、ZipSupport、XlsxReader

**Files:**
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/BillModels.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/ExcelDate.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/CsvReader.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/ZipSupport.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/XlsxReader.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/ExcelDateTest.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/CsvReaderTest.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/XlsxReaderTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `DefaultData.Keys`、`TransactionEntity.importRef`；现有 `Ids.stable`、`TxType`、`CategoryEntity`。
- Produces:
  - `enum class BillPlatform(val displayName: String, val accountKey: String, val refPrefix: String, val defaultEmoji: String)`：`WECHAT("微信", Keys.ACCOUNT_WECHAT, "wechat", "💚")`、`ALIPAY("支付宝", Keys.ACCOUNT_ALIPAY, "alipay", "💙")`
  - `enum class BillDirection { EXPENSE, INCOME, NEUTRAL, INVALID }`
  - `enum class ImportScope(val label: String) { CURRENT_MONTH("本月账单"), LAST_THREE_MONTHS("最近三月账单") }`
  - `enum class SkipReason(val label: String)`：`INVALID("无效记录")`、`NEUTRAL("不计收支")`、`CLOSED_OR_REFUNDED("关闭或已退款")`、`ZERO_AMOUNT("零金额")`、`OUT_OF_SCOPE("非本月")`、`DUPLICATE("已导入过（重复）")`
  - `enum class CategorySlot(val type: TxType, val builtInKey: String)` + `val builtInId: String get() = Ids.stable(builtInKey)`（15 项，见下方代码）
  - `BillRecord`、`ParsedBill`、`ParseResult`（`Success(bill)` / `Failure(message)`）、`PlannedImport`、`ImportPlan`
  - `PreviewCategoryRow`、`SkippedStat`、`PreviewAccount`、`BillImportPreview`、`BillImportSession`、`BillImportPrepareResult`、`ImportOutcome`
  - `object ExcelDate { fun parse(raw: String): Long?; fun parseText(text: String): Long? }`
  - `object CsvReader { fun decodeText(bytes: ByteArray): String; fun parseCsv(text: String): List<List<String>> }`
  - `internal object ZipSupport { const val MAX_ENTRY_BYTES; const val MAX_TOTAL_BYTES; fun readEntries(bytes: ByteArray): Map<String, ByteArray> }`
  - `object XlsxReader { fun looksLikeXlsx(bytes: ByteArray): Boolean; fun readRows(bytes: ByteArray): List<List<String>> }`

- [ ] **Step 1: 写失败测试**

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/ExcelDateTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Excel 序列值与文本时间解析测试（断言按设备本地时区换算后的本地时间，与时区无关）。 */
class ExcelDateTest {
    private fun localText(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()

    @Test
    fun parse_serial_convertsToLocalDateTime() {
        assertEquals("2026-12-30T23:57:23", localText(ExcelDate.parse("46386.99818287037")!!))
        assertEquals("2026-09-30T11:03:02", localText(ExcelDate.parse("46295.460439814815")!!))
    }

    @Test
    fun parse_textDateTime_parsesSecondsAndMinutes() {
        assertEquals("2026-12-30T12:03:50", localText(ExcelDate.parse("2026-12-30 12:03:50")!!))
        assertEquals("2026-12-30T12:03", localText(ExcelDate.parse("2026-12-30 12:03")!!))
    }

    @Test
    fun parse_invalidInput_returnsNull() {
        assertNull(ExcelDate.parse(""))
        assertNull(ExcelDate.parse("abc"))
        assertNull(ExcelDate.parse("0"))
        assertNull(ExcelDate.parse("-1"))
    }
}
```

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/CsvReaderTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

/** CSV 解码与解析测试。 */
class CsvReaderTest {
    @Test
    fun parseCsv_handlesQuotedCommasNewlinesAndEscapedQuotes() {
        val text = "a,b,c\n1,\"x,y\",\"he said \"\"hi\"\"\"\n2,\"line1\nline2\",z\n"
        val rows = CsvReader.parseCsv(text)
        assertEquals(listOf("a", "b", "c"), rows[0])
        assertEquals(listOf("1", "x,y", "he said \"hi\""), rows[1])
        assertEquals(listOf("2", "line1\nline2", "z"), rows[2])
    }

    @Test
    fun parseCsv_trimsFieldsAndKeepsTrailingEmptyColumn() {
        val rows = CsvReader.parseCsv("a, b ,\n1, 2 ,\t\n")
        assertEquals(listOf("a", "b", ""), rows[0])
        assertEquals(listOf("1", "2", ""), rows[1])
    }

    @Test
    fun decodeText_detectsUtf8Bom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val text = "交易时间,金额\n2026-12-30,1.00"
        assertEquals(text, CsvReader.decodeText(bom + text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun decodeText_fallsBackToGb18030() {
        val text = "交易时间,交易对方\n2026-12-30,石家庄金融职业学院"
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        assertEquals(text, CsvReader.decodeText(bytes))
    }
}
```

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/XlsxReaderTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 最小 xlsx 读取器测试：测试内用 ZipOutputStream 现造最小 xlsx。 */
class XlsxReaderTest {
    private fun zipOf(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readRows_readsSharedStringsRichTextInlineStrAndSparseColumns() {
        val shared = """<?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>交易时间</t></si>
              <si><r><t>收</t></r><r><t>/支</t></r></si>
              <si><t>支出</t></si>
            </sst>"""
        val sheet = """<?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>商品</t></is></c></row>
              <row r="2"><c r="B2" t="s"><v>2</v></c><c r="D2"><v>12.7</v></c></row>
              <row r="3"><c r="A3" t="s"><v>1</v></c></row>
            </sheetData></worksheet>"""
        val bytes = zipOf(mapOf("xl/worksheets/sheet1.xml" to sheet, "xl/sharedStrings.xml" to shared))
        val rows = XlsxReader.readRows(bytes)
        assertEquals(listOf("交易时间", "", "商品"), rows[0])
        assertEquals(listOf("", "支出", "", "12.7"), rows[1])
        assertEquals(listOf("收/支"), rows[2])
        assertTrue(XlsxReader.looksLikeXlsx(bytes))
        assertFalse(XlsxReader.looksLikeXlsx("not a zip".toByteArray()))
    }

    @Test
    fun readRows_fallsBackToNumberedSheetWithoutSharedStrings() {
        val sheet = """<worksheet><sheetData><row r="1"><c r="A1"><v>42</v></c><c r="B1" t="inlineStr"><is><t>文本</t></is></c></row></sheetData></worksheet>"""
        val bytes = zipOf(mapOf("xl/workbook.xml" to "<workbook/>", "xl/worksheets/sheet7.xml" to sheet))
        val rows = XlsxReader.readRows(bytes)
        assertEquals(listOf("42", "文本"), rows[0])
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.ExcelDateTest" --tests "com.zh.jianji.data.billimport.CsvReaderTest" --tests "com.zh.jianji.data.billimport.XlsxReaderTest" --console=plain`
Expected: FAIL，报 `Unresolved reference: ExcelDate` / `CsvReader` / `XlsxReader`。

- [ ] **Step 3: 创建 `BillModels.kt`**

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids

/** 账单来源平台：显示名、默认账户稳定键、去重键前缀与默认账户 emoji。 */
enum class BillPlatform(
    val displayName: String,
    val accountKey: String,
    val refPrefix: String,
    val defaultEmoji: String
) {
    WECHAT("微信", DefaultData.Keys.ACCOUNT_WECHAT, "wechat", "💚"),
    ALIPAY("支付宝", DefaultData.Keys.ACCOUNT_ALIPAY, "alipay", "💙")
}

/** 账单行方向：支出 / 收入 / 不计收支（中性）/ 无效行。 */
enum class BillDirection { EXPENSE, INCOME, NEUTRAL, INVALID }

/** 导入范围：本月账单 / 最近三月账单。 */
enum class ImportScope(val label: String) {
    CURRENT_MONTH("本月账单"),
    LAST_THREE_MONTHS("最近三月账单")
}

/** 记录被跳过的原因（预览统计文案）。 */
enum class SkipReason(val label: String) {
    INVALID("无效记录"),
    NEUTRAL("不计收支"),
    CLOSED_OR_REFUNDED("关闭或已退款"),
    ZERO_AMOUNT("零金额"),
    OUT_OF_SCOPE("非本月"),
    DUPLICATE("已导入过（重复）")
}

/** 自动归类槽位，绑定内置分类的稳定 ID。 */
enum class CategorySlot(val type: TxType, val builtInKey: String) {
    FOOD(TxType.EXPENSE, DefaultData.Keys.EXPENSE_FOOD),
    TRANSPORT(TxType.EXPENSE, DefaultData.Keys.EXPENSE_TRANSPORT),
    DAILY(TxType.EXPENSE, DefaultData.Keys.EXPENSE_DAILY),
    MEDICAL(TxType.EXPENSE, DefaultData.Keys.EXPENSE_MEDICAL),
    FUN(TxType.EXPENSE, DefaultData.Keys.EXPENSE_FUN),
    STUDY(TxType.EXPENSE, DefaultData.Keys.EXPENSE_STUDY),
    SHOPPING(TxType.EXPENSE, DefaultData.Keys.EXPENSE_SHOPPING),
    GIFT(TxType.EXPENSE, DefaultData.Keys.EXPENSE_GIFT),
    OTHER_EXPENSE(TxType.EXPENSE, DefaultData.Keys.EXPENSE_OTHER),
    SALARY(TxType.INCOME, DefaultData.Keys.INCOME_SALARY),
    PARTTIME(TxType.INCOME, DefaultData.Keys.INCOME_PARTTIME),
    BONUS(TxType.INCOME, DefaultData.Keys.INCOME_BONUS),
    INVEST(TxType.INCOME, DefaultData.Keys.INCOME_INVEST),
    REDPACKET(TxType.INCOME, DefaultData.Keys.INCOME_REDPACKET),
    OTHER_INCOME(TxType.INCOME, DefaultData.Keys.INCOME_OTHER);

    /** 内置分类稳定 ID（与 DefaultData 建库时一致）。 */
    val builtInId: String get() = Ids.stable(builtInKey)
}

/** 从账单文件解析出的单条记录（尚未过滤与归类）。 */
data class BillRecord(
    val occurredAt: Long,
    val direction: BillDirection,
    val amountCents: Long,
    val kind: String,
    val party: String,
    val goods: String,
    val status: String,
    val orderId: String
)

/** 一份账单文件的解析结果（rangeStart / rangeEnd 来自文件头说明，取不到为 null）。 */
data class ParsedBill(
    val platform: BillPlatform,
    val rangeStart: Long?,
    val rangeEnd: Long?,
    val records: List<BillRecord>
)

/** 文件解析入口结果。 */
sealed interface ParseResult {
    data class Success(val bill: ParsedBill) : ParseResult
    data class Failure(val message: String) : ParseResult
}

/** 计划写入的一条账单（已过滤、归类，含备注与去重键）。 */
data class PlannedImport(
    val type: TxType,
    val amountCents: Long,
    val occurredAt: Long,
    val slot: CategorySlot,
    val note: String,
    val importRef: String
)

/** 纯函数生成的导入计划：计划项 + 收支汇总 + 跳过统计。 */
data class ImportPlan(
    val scope: ImportScope,
    val totalRecords: Int,
    val items: List<PlannedImport>,
    val expenseCount: Int,
    val expenseCents: Long,
    val incomeCount: Int,
    val incomeCents: Long,
    val skipped: Map<SkipReason, Int>
)

/** 预览中的分类分布行。 */
data class PreviewCategoryRow(
    val categoryId: String,
    val name: String,
    val emoji: String,
    val colorHex: String,
    val type: TxType,
    val count: Int,
    val cents: Long
)

/** 预览中的跳过统计行。 */
data class SkippedStat(val reason: SkipReason, val count: Int)

/** 预览中的目标账户信息。 */
data class PreviewAccount(
    val name: String,
    val emoji: String,
    val willCreate: Boolean
)

/** 导入预览（UI 直接渲染）。 */
data class BillImportPreview(
    val platform: BillPlatform,
    val rangeStart: Long?,
    val rangeEnd: Long?,
    val scope: ImportScope,
    val totalRecords: Int,
    val importCount: Int,
    val expenseCount: Int,
    val expenseCents: Long,
    val incomeCount: Int,
    val incomeCents: Long,
    val categoryRows: List<PreviewCategoryRow>,
    val skipped: List<SkippedStat>,
    val account: PreviewAccount
)

/** 一次导入会话：保存解析结果与生成预览所需的快照（查重集合、分类、目标账户）。 */
class BillImportSession internal constructor(
    val bill: ParsedBill,
    internal val existingRefs: Set<String>,
    internal val activeCategories: List<CategoryEntity>,
    internal val accountName: String,
    internal val accountEmoji: String,
    internal val accountWillCreate: Boolean
)

/** 准备导入的结果：就绪（含默认范围与预览）或失败文案。 */
sealed interface BillImportPrepareResult {
    data class Ready(
        val session: BillImportSession,
        val defaultScope: ImportScope,
        val preview: BillImportPreview
    ) : BillImportPrepareResult

    data class Failure(val message: String) : BillImportPrepareResult
}

/** 确认导入的结果。 */
data class ImportOutcome(
    val platform: BillPlatform,
    val accountName: String,
    val insertedCount: Int,
    val duplicateCount: Int
)
```

- [ ] **Step 4: 创建 `ExcelDate.kt`**

```kotlin
package com.zh.jianji.data.billimport

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.roundToLong

/** 日期换算：Excel 序列值（1899-12-30 为 0 天）与账单文本时间转本地时区毫秒。 */
object ExcelDate {
    private const val MAX_SERIAL = 2_958_465.0

    private val dateTimeFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    )

    /** 解析 Excel 序列值或 "yyyy-MM-dd HH:mm:ss" 文本为本地时区毫秒，失败返回 null。 */
    fun parse(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val serial = text.toDoubleOrNull()
        if (serial != null) {
            if (serial <= 0.0 || serial >= MAX_SERIAL) return null
            // 序列值表示本地墙钟时间：1899-12-30T00:00 起加四舍五入到秒的偏移，再按设备时区转时间戳
            val seconds = (serial * 86_400.0).roundToLong()
            val local = LocalDateTime.of(1899, 12, 30, 0, 0).plusSeconds(seconds)
            return local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return parseText(text)
    }

    /** 解析 "yyyy-MM-dd HH:mm:ss" / "yyyy-MM-dd HH:mm" 文本为本地时区毫秒，失败返回 null。 */
    fun parseText(text: String): Long? {
        val trimmed = text.trim()
        for (formatter in dateTimeFormatters) {
            try {
                return LocalDateTime.parse(trimmed, formatter).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            } catch (e: DateTimeParseException) {
                // 格式不匹配，继续尝试下一种
            }
        }
        return null
    }
}
```

- [ ] **Step 5: 创建 `CsvReader.kt`**

```kotlin
package com.zh.jianji.data.billimport

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** CSV 文本解码与解析：UTF-8 BOM / 严格 UTF-8 / GB18030 回退，引号感知状态机。 */
object CsvReader {
    private val GB18030: Charset = Charset.forName("GB18030")

    /** 字节解码：带 UTF-8 BOM 直接按 UTF-8；否则严格 UTF-8 试解，遇非法字节回退 GB18030（支付宝账单）。 */
    fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, GB18030)
        }
    }

    /** 解析 CSV 文本为行列表：支持字段内逗号、换行与 "" 转义；每个字段做 trim。 */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        val length = text.length
        var i = if (length > 0 && text[0] == '\uFEFF') 1 else 0
        while (i < length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString().trim())
                        field.setLength(0)
                    }
                    '\r' -> {
                        // \r\n 中的 \r 忽略，单独的 \r 也按换行处理
                        if (i + 1 >= length || text[i + 1] != '\n') {
                            row.add(field.toString().trim())
                            field.setLength(0)
                            rows.add(row)
                            row = ArrayList()
                        }
                    }
                    '\n' -> {
                        row.add(field.toString().trim())
                        field.setLength(0)
                        rows.add(row)
                        row = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString().trim())
            rows.add(row)
        }
        return rows
    }
}
```

- [ ] **Step 6: 创建 `ZipSupport.kt`**

```kotlin
package com.zh.jianji.data.billimport

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** zip 解包工具：限制单条目与总解压大小，供 xlsx 读取与压缩包账单解包共用。 */
internal object ZipSupport {
    /** 单个条目解压上限 20 MiB（与账单文件大小上限一致）。 */
    const val MAX_ENTRY_BYTES = 20 * 1024 * 1024

    /** 一次解包总大小上限 40 MiB，防止异常压缩包占用过多内存。 */
    const val MAX_TOTAL_BYTES = 40 * 1024 * 1024

    /** 解出全部非目录条目（路径分隔符统一为 /）；超限或格式错误抛异常。 */
    fun readEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_ENTRY_BYTES) throw IllegalStateException("zip 条目过大")
                }
                total += out.size()
                if (total > MAX_TOTAL_BYTES) throw IllegalStateException("zip 内容过大")
                result[entry.name.replace('\\', '/')] = out.toByteArray()
            }
        }
        return result
    }
}
```

- [ ] **Step 7: 创建 `XlsxReader.kt`**

```kotlin
package com.zh.jianji.data.billimport

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** 最小 xlsx 读取器：读取共享字符串与第一张工作表，输出按列对齐的字符串矩阵。 */
object XlsxReader {
    private val sheetNameRegex = Regex("^xl/worksheets/sheet\\d+\\.xml$")

    /** 判断字节串是否为 xlsx（zip 内包含 xl/workbook.xml 或 xl/worksheets/ 条目）。 */
    fun looksLikeXlsx(bytes: ByteArray): Boolean = try {
        ZipSupport.readEntries(bytes).keys.any { it == "xl/workbook.xml" || it.startsWith("xl/worksheets/") }
    } catch (e: Exception) {
        false
    }

    /** 解析 xlsx 字节为行列表；结构异常时抛异常，由调用方转成友好提示。 */
    fun readRows(bytes: ByteArray): List<List<String>> {
        val entries = ZipSupport.readEntries(bytes)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetName = when {
            entries.containsKey("xl/worksheets/sheet1.xml") -> "xl/worksheets/sheet1.xml"
            else -> entries.keys.firstOrNull { sheetNameRegex.matches(it) }
                ?: throw IllegalStateException("xlsx 中找不到工作表")
        }
        return parseSheet(entries.getValue(sheetName), sharedStrings)
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val nodes = parseXml(bytes).getElementsByTagName("si")
        val result = ArrayList<String>(nodes.length)
        for (i in 0 until nodes.length) {
            result.add(collectText(nodes.item(i)))
        }
        return result
    }

    /** 汇总节点下全部 <t> 文本（兼容富文本 <r><t>）。 */
    private fun collectText(node: Node): String {
        val builder = StringBuilder()
        val tNodes = (node as? Element)?.getElementsByTagName("t") ?: return ""
        for (i in 0 until tNodes.length) {
            builder.append(tNodes.item(i).textContent ?: "")
        }
        return builder.toString()
    }

    private fun parseSheet(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rowNodes = parseXml(bytes).getElementsByTagName("row")
        val rows = ArrayList<List<String>>(rowNodes.length)
        for (i in 0 until rowNodes.length) {
            val rowElement = rowNodes.item(i) as? Element ?: continue
            val cells = rowElement.getElementsByTagName("c")
            val values = ArrayList<String>()
            for (j in 0 until cells.length) {
                val cell = cells.item(j) as? Element ?: continue
                val colIndex = columnIndex(cell.getAttribute("r"))
                val target = if (colIndex >= 0) colIndex else values.size
                while (values.size < target) values.add("")
                val value = readCellValue(cell, sharedStrings)
                if (target == values.size) values.add(value) else values[target] = value
            }
            rows.add(values)
        }
        return rows
    }

    /** 单元格引用（如 "C7"）→ 0 基列号；无字母返回 -1。 */
    private fun columnIndex(ref: String): Int {
        var index = 0
        var found = false
        for (ch in ref) {
            val lower = ch.lowercaseChar()
            if (lower in 'a'..'z') {
                index = index * 26 + (lower - 'a' + 1)
                found = true
            } else {
                break
            }
        }
        return if (found) index - 1 else -1
    }

    private fun readCellValue(cell: Element, sharedStrings: List<String>): String {
        return when (cell.getAttribute("t")) {
            "s" -> {
                val index = childText(cell, "v")?.trim()?.toIntOrNull() ?: return ""
                sharedStrings.getOrElse(index) { "" }
            }
            "inlineStr" -> collectText(cell)
            else -> childText(cell, "v") ?: ""
        }
    }

    /** 取直接子元素 <tag> 的文本，不存在返回 null。 */
    private fun childText(parent: Element, tag: String): String? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tag) return node.textContent ?: ""
        }
        return null
    }

    private fun parseXml(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        // 关闭 DOCTYPE 与外部实体，防 XXE；不同解析器支持的特性名不一致，失败时忽略
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(ByteArrayInputStream(bytes)))
    }
}
```

- [ ] **Step 8: 运行测试确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.ExcelDateTest" --tests "com.zh.jianji.data.billimport.CsvReaderTest" --tests "com.zh.jianji.data.billimport.XlsxReaderTest" --console=plain`
Expected: PASS。

---

### Task 3: 平台解析器与文件入口 —— WechatBillParser、AlipayBillParser、BillImportParser

**Files:**
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/BillImportParser.kt`（含 `extractFileRange`）
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/WechatBillParser.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/AlipayBillParser.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/BillTestSupport.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportParserTest.kt`

**Interfaces:**
- Consumes: Task 2 的 `BillModels`（`BillPlatform`、`BillDirection`、`BillRecord`、`ParsedBill`、`ParseResult`）、`ExcelDate.parse/parseText`、`CsvReader.decodeText/parseCsv`、`XlsxReader.looksLikeXlsx/readRows`、`ZipSupport.readEntries`、现有 `Money.parseDecimalToCents`。
- Produces:
  - `object BillImportParser { const val UNRECOGNIZED_MESSAGE; const val NO_BILL_IN_ZIP_MESSAGE; internal fun parseAmountCents(raw: String): Long?; fun parse(bytes: ByteArray): ParseResult; internal fun parseRows(rows: List<List<String>>): ParsedBill? }`
  - `internal fun extractFileRange(rows: List<List<String>>, headerIndex: Int): Pair<Long?, Long?>`（同文件顶层函数）
  - `object WechatBillParser { fun isHeader(row: List<String>): Boolean; fun parse(rows: List<List<String>>): ParsedBill }`
  - `object AlipayBillParser { fun isHeader(row: List<String>): Boolean; fun parse(rows: List<List<String>>): ParsedBill }`

- [ ] **Step 1: 写失败测试**

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/BillTestSupport.kt`：

```kotlin
package com.zh.jianji.data.billimport

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 测试辅助：构造最小 xlsx、zip 压缩包与微信账单行。 */
internal object BillTestSupport {
    const val WECHAT_HEADER_ROW = "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注"
    const val ALIPAY_HEADER_ROW = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"

    private fun colName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, 'A' + (n % 26))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    private fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** 把若干命名文件打成 zip 压缩包。 */
    fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** 用 inlineStr 生成最简单的 xlsx（数值也按文本写入，解析器会再按文本转换）。 */
    fun xlsxOf(rows: List<List<String>>): ByteArray {
        val sheet = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            rows.forEachIndexed { r, cells ->
                append("<row r=\"${r + 1}\">")
                cells.forEachIndexed { c, value ->
                    if (value.isNotEmpty()) {
                        append("<c r=\"${colName(c)}${r + 1}\" t=\"inlineStr\"><is><t>")
                        append(escapeXml(value))
                        append("</t></is></c>")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        return zipOf(mapOf("xl/worksheets/sheet1.xml" to sheet.toByteArray(Charsets.UTF_8)))
    }

    /** 构造微信账单数据行（11 列，顺序同真实导出）。 */
    fun wechatRow(
        time: String,
        kind: String,
        party: String,
        goods: String,
        direction: String,
        amount: String,
        status: String,
        orderId: String
    ): List<String> = listOf(time, kind, party, goods, direction, amount, "", status, orderId, "", "")
}
```

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportParserTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/** 账单文件入口解析测试：xlsx、GB18030 csv、zip 包装与平台识别。 */
class BillImportParserTest {
    private val wechatRows = listOf(
        listOf("微信支付账单明细"),
        listOf("起始时间：[2026-09-30 00:00:00] 终止时间：[2026-12-31 10:52:29]"),
        BillTestSupport.WECHAT_HEADER_ROW.split(","),
        BillTestSupport.wechatRow("46386.99818287037", "商户消费", "美团", "谷粮湾鸭腿饭", "支出", "¥15.00", "支付成功", "4200001\t"),
        BillTestSupport.wechatRow("46381.74706018518", "微信红包", "李文彬", "/", "收入", "¥0.52", "已存入零钱", "m100001")
    )

    private val alipayRows = listOf(
        listOf("支付宝交易明细"),
        listOf("起始时间：[2026-09-30 10:59:58] 终止时间：[2026-12-31 23:59:59]"),
        BillTestSupport.ALIPAY_HEADER_ROW.split(","),
        listOf("2026-12-30 12:03:50", "餐饮美食", "美团", "x***@qq.com", "美团拼好饭", "支出", "12.70", "余额宝", "交易成功", "20261230001\t", "M1\t", "备注"),
        listOf("2026-12-13 08:10:00", "医疗健康", "河北以岭医院", "yy***@163.com", "医保支付(不含自费)", "不计收支", "0.00", "银行卡", "交易成功", "20261213001\t", "M2\t", "备注")
    )

    @Test
    fun parse_wechatXlsx_mapsFieldsAndRange() {
        val result = BillImportParser.parse(BillTestSupport.xlsxOf(wechatRows))
        assertTrue(result is ParseResult.Success)
        val bill = (result as ParseResult.Success).bill
        assertEquals(BillPlatform.WECHAT, bill.platform)
        assertEquals(ExcelDate.parseText("2026-09-30 00:00:00"), bill.rangeStart)
        assertEquals(ExcelDate.parseText("2026-12-31 10:52:29"), bill.rangeEnd)
        assertEquals(2, bill.records.size)
        val first = bill.records[0]
        assertEquals(BillDirection.EXPENSE, first.direction)
        assertEquals(1500L, first.amountCents)
        assertEquals("美团", first.party)
        assertEquals("谷粮湾鸭腿饭", first.goods)
        assertEquals("支付成功", first.status)
        assertEquals("4200001", first.orderId)
        assertEquals(BillDirection.INCOME, bill.records[1].direction)
        assertEquals(52L, bill.records[1].amountCents)
        assertEquals("李文彬", bill.records[1].party)
    }

    @Test
    fun parse_alipayGb18030Csv_mapsFieldsAndTrimsTabs() {
        val text = alipayRows.joinToString("\r\n") { it.joinToString(",") }
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        val result = BillImportParser.parse(bytes)
        assertTrue(result is ParseResult.Success)
        val bill = (result as ParseResult.Success).bill
        assertEquals(BillPlatform.ALIPAY, bill.platform)
        assertEquals(ExcelDate.parseText("2026-09-30 10:59:58"), bill.rangeStart)
        assertEquals(ExcelDate.parseText("2026-12-31 23:59:59"), bill.rangeEnd)
        assertEquals(2, bill.records.size)
        val first = bill.records[0]
        assertEquals(BillDirection.EXPENSE, first.direction)
        assertEquals(1270L, first.amountCents)
        assertEquals("餐饮美食", first.kind)
        assertEquals("美团拼好饭", first.goods)
        assertEquals("20261230001", first.orderId)
        assertEquals("交易成功", first.status)
        val second = bill.records[1]
        assertEquals(BillDirection.NEUTRAL, second.direction)
        assertEquals(0L, second.amountCents)
    }

    @Test
    fun parse_wechatCsvAndXlsx_produceSameBill() {
        val csvText = wechatRows.joinToString("\n") { row ->
            row.joinToString(",") { field -> "\"${field.replace("\"", "\"\"")}\"" }
        }
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val fromCsv = (BillImportParser.parse(bom + csvText.toByteArray(Charsets.UTF_8)) as ParseResult.Success).bill
        val fromXlsx = (BillImportParser.parse(BillTestSupport.xlsxOf(wechatRows)) as ParseResult.Success).bill
        assertEquals(fromXlsx, fromCsv)
    }

    @Test
    fun parse_zipContainingXlsxOrCsv_extractsBill() {
        val xlsxZip = BillTestSupport.zipOf(
            mapOf(
                "__MACOSX/._bill.xlsx" to byteArrayOf(1, 2, 3),
                ".hidden.csv" to "x".toByteArray(),
                "账单/微信支付账单.xlsx" to BillTestSupport.xlsxOf(wechatRows)
            )
        )
        val fromXlsxZip = BillImportParser.parse(xlsxZip)
        assertTrue(fromXlsxZip is ParseResult.Success)
        assertNotNull((fromXlsxZip as ParseResult.Success).bill)
        assertEquals(BillPlatform.WECHAT, fromXlsxZip.bill.platform)

        val csvText = alipayRows.joinToString("\n") { it.joinToString(",") }
        val csvZip = BillTestSupport.zipOf(
            mapOf("支付宝交易明细.csv" to csvText.toByteArray(Charset.forName("GB18030")))
        )
        val fromCsvZip = BillImportParser.parse(csvZip)
        assertTrue(fromCsvZip is ParseResult.Success)
        assertEquals(BillPlatform.ALIPAY, (fromCsvZip as ParseResult.Success).bill.platform)
        assertEquals(2, (fromCsvZip as ParseResult.Success).bill.records.size)
    }

    @Test
    fun parse_zipWithoutBill_returnsFriendlyFailure() {
        val zip = BillTestSupport.zipOf(mapOf("readme.txt" to "hello".toByteArray()))
        val result = BillImportParser.parse(zip)
        assertEquals(ParseResult.Failure(BillImportParser.NO_BILL_IN_ZIP_MESSAGE), result)
    }

    @Test
    fun parse_unrecognizedAndEmpty_returnsFailure() {
        val unknown = BillImportParser.parse("姓名,金额\n张三,10".toByteArray(Charsets.UTF_8))
        assertEquals(ParseResult.Failure(BillImportParser.UNRECOGNIZED_MESSAGE), unknown)
        assertTrue(BillImportParser.parse(ByteArray(0)) is ParseResult.Failure)
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.BillImportParserTest" --console=plain`
Expected: FAIL，报 `Unresolved reference: BillImportParser` / `BillTestSupport`。

- [ ] **Step 3: 创建 `BillImportParser.kt`**

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.util.Money

private val rangeStartRegex = Regex("起始时间：\\[([^]]+)]")
private val rangeEndRegex = Regex("终止时间：\\[([^]]+)]")

/** 在表头之前的说明行里提取账单文件的「起始时间 / 终止时间」，取不到返回 null。 */
internal fun extractFileRange(rows: List<List<String>>, headerIndex: Int): Pair<Long?, Long?> {
    var start: Long? = null
    var end: Long? = null
    for (i in 0 until headerIndex) {
        val line = rows[i].joinToString(" ")
        if (start == null) start = rangeStartRegex.find(line)?.groupValues?.get(1)?.let(ExcelDate::parseText)
        if (end == null) end = rangeEndRegex.find(line)?.groupValues?.get(1)?.let(ExcelDate::parseText)
    }
    return start to end
}

/** 账单文件解析入口：自动判断 zip / xlsx / csv，按表头识别平台并分派到对应解析器。 */
object BillImportParser {
    /** 无法识别文件时的统一提示文案。 */
    const val UNRECOGNIZED_MESSAGE = "无法识别该文件：请选择微信支付或支付宝导出的原始账单文件（xlsx / csv / zip）"

    /** 压缩包内找不到账单文件时的提示文案。 */
    const val NO_BILL_IN_ZIP_MESSAGE = "压缩包里没有找到账单文件（xlsx / csv）"

    /** 解析金额文本为分：去掉空白与货币符号后交给 Money 校验，非法返回 null。 */
    internal fun parseAmountCents(raw: String): Long? {
        val cleaned = raw.trim().replace("¥", "").replace("￥", "").replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        return Money.parseDecimalToCents(cleaned, allowNegative = false)
    }

    /** 解析账单文件字节（xlsx / csv / 内含账单的 zip），返回成功结果或失败提示。 */
    fun parse(bytes: ByteArray): ParseResult {
        if (bytes.isEmpty()) return ParseResult.Failure("文件内容为空")
        return try {
            var payload = bytes
            // 普通 zip 压缩包：先解出第一个账单文件（xlsx 本身也是 zip，要先排除）
            if (isZip(bytes) && !XlsxReader.looksLikeXlsx(bytes)) {
                payload = extractBillFromZip(bytes) ?: return ParseResult.Failure(NO_BILL_IN_ZIP_MESSAGE)
            }
            val rows = if (isZip(payload)) {
                XlsxReader.readRows(payload)
            } else {
                CsvReader.parseCsv(CsvReader.decodeText(payload))
            }
            val bill = parseRows(rows) ?: return ParseResult.Failure(UNRECOGNIZED_MESSAGE)
            ParseResult.Success(bill)
        } catch (e: Exception) {
            ParseResult.Failure("无法读取账单文件，请确认文件未损坏且为微信或支付宝导出的原始账单（xlsx / csv / zip）")
        }
    }

    /** 从行矩阵中识别平台并解析，不认识返回 null。 */
    internal fun parseRows(rows: List<List<String>>): ParsedBill? = when {
        rows.any { WechatBillParser.isHeader(it) } -> WechatBillParser.parse(rows)
        rows.any { AlipayBillParser.isHeader(it) } -> AlipayBillParser.parse(rows)
        else -> null
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    /** 从压缩包里找第一个 xlsx / csv 文件（跳过目录、隐藏文件与 __MACOSX）。 */
    private fun extractBillFromZip(bytes: ByteArray): ByteArray? {
        val entries = ZipSupport.readEntries(bytes)
        val candidate = entries.entries.firstOrNull { (path, _) ->
            val fileName = path.substringAfterLast('/')
            val lowerPath = path.lowercase()
            !fileName.startsWith(".") &&
                !lowerPath.startsWith("__macosx/") &&
                !lowerPath.contains("/__macosx/") &&
                (lowerPath.endsWith(".xlsx") || lowerPath.endsWith(".csv"))
        } ?: return null
        return candidate.value
    }
}
```

- [ ] **Step 4: 创建 `WechatBillParser.kt`**

```kotlin
package com.zh.jianji.data.billimport

/** 微信支付账单解析（xlsx 与列结构一致的 csv 共用）：表头定位、范围提取与字段映射。 */
object WechatBillParser {
    /** 是否为微信账单表头：第一个非空单元格是「交易时间」且包含「交易单号」。 */
    fun isHeader(row: List<String>): Boolean {
        val names = row.map { it.trim() }
        return names.firstOrNull { it.isNotEmpty() } == "交易时间" && names.contains("交易单号")
    }

    /** 解析微信账单行矩阵；找不到表头或缺少必需列时抛异常。 */
    fun parse(rows: List<List<String>>): ParsedBill {
        val headerIndex = rows.indexOfFirst { isHeader(it) }
        if (headerIndex < 0) throw IllegalStateException("找不到微信账单表头")
        val header = rows[headerIndex].map { it.trim() }
        val timeIdx = header.indexOf("交易时间")
        val kindIdx = header.indexOf("交易类型")
        val partyIdx = header.indexOf("交易对方")
        val goodsIdx = header.indexOf("商品")
        val dirIdx = header.indexOf("收/支")
        val amountIdx = header.indexOf("金额(元)")
        val statusIdx = header.indexOf("当前状态")
        val orderIdx = header.indexOf("交易单号")
        require(listOf(timeIdx, kindIdx, partyIdx, goodsIdx, dirIdx, amountIdx, statusIdx, orderIdx).all { it >= 0 }) {
            "微信账单缺少必要列"
        }
        val (rangeStart, rangeEnd) = extractFileRange(rows, headerIndex)
        val records = ArrayList<BillRecord>()
        for (i in headerIndex + 1 until rows.size) {
            val row = rows[i]
            if (row.all { it.isBlank() }) continue
            fun cell(index: Int): String = row.getOrNull(index)?.trim().orEmpty()
            val occurredAt = ExcelDate.parse(cell(timeIdx))
            val direction = when (cell(dirIdx)) {
                "支出" -> BillDirection.EXPENSE
                "收入" -> BillDirection.INCOME
                else -> BillDirection.NEUTRAL
            }
            records.add(
                BillRecord(
                    occurredAt = occurredAt ?: 0L,
                    direction = if (occurredAt == null) BillDirection.INVALID else direction,
                    amountCents = BillImportParser.parseAmountCents(cell(amountIdx)) ?: 0L,
                    kind = cell(kindIdx),
                    party = cell(partyIdx),
                    goods = cell(goodsIdx),
                    status = cell(statusIdx),
                    orderId = cell(orderIdx)
                )
            )
        }
        return ParsedBill(BillPlatform.WECHAT, rangeStart, rangeEnd, records)
    }
}
```

- [ ] **Step 5: 创建 `AlipayBillParser.kt`**

```kotlin
package com.zh.jianji.data.billimport

/** 支付宝账单解析（csv）：表头定位、范围提取与字段映射。 */
object AlipayBillParser {
    /** 是否为支付宝账单表头：第一个非空单元格是「交易时间」且包含「交易订单号」。 */
    fun isHeader(row: List<String>): Boolean {
        val names = row.map { it.trim() }
        return names.firstOrNull { it.isNotEmpty() } == "交易时间" && names.contains("交易订单号")
    }

    /** 解析支付宝账单行矩阵；找不到表头或缺少必需列时抛异常。 */
    fun parse(rows: List<List<String>>): ParsedBill {
        val headerIndex = rows.indexOfFirst { isHeader(it) }
        if (headerIndex < 0) throw IllegalStateException("找不到支付宝账单表头")
        val header = rows[headerIndex].map { it.trim() }
        val timeIdx = header.indexOf("交易时间")
        val categoryIdx = header.indexOf("交易分类")
        val partyIdx = header.indexOf("交易对方")
        val goodsIdx = header.indexOf("商品说明")
        val dirIdx = header.indexOf("收/支")
        val amountIdx = header.indexOf("金额")
        val statusIdx = header.indexOf("交易状态")
        val orderIdx = header.indexOf("交易订单号")
        require(listOf(timeIdx, categoryIdx, partyIdx, goodsIdx, dirIdx, amountIdx, statusIdx, orderIdx).all { it >= 0 }) {
            "支付宝账单缺少必要列"
        }
        val (rangeStart, rangeEnd) = extractFileRange(rows, headerIndex)
        val records = ArrayList<BillRecord>()
        for (i in headerIndex + 1 until rows.size) {
            val row = rows[i]
            if (row.all { it.isBlank() }) continue
            fun cell(index: Int): String = row.getOrNull(index)?.trim().orEmpty()
            val occurredAt = ExcelDate.parseText(cell(timeIdx))
            val direction = when (cell(dirIdx)) {
                "支出" -> BillDirection.EXPENSE
                "收入" -> BillDirection.INCOME
                else -> BillDirection.NEUTRAL
            }
            records.add(
                BillRecord(
                    occurredAt = occurredAt ?: 0L,
                    direction = if (occurredAt == null) BillDirection.INVALID else direction,
                    amountCents = BillImportParser.parseAmountCents(cell(amountIdx)) ?: 0L,
                    kind = cell(categoryIdx),
                    party = cell(partyIdx),
                    goods = cell(goodsIdx),
                    status = cell(statusIdx),
                    orderId = cell(orderIdx)
                )
            )
        }
        return ParsedBill(BillPlatform.ALIPAY, rangeStart, rangeEnd, records)
    }
}
```

- [ ] **Step 6: 运行测试确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.BillImportParserTest" --console=plain`
Expected: PASS（6 个用例全部通过）。

---

### Task 4: 自动归类与导入计划纯函数 —— CategoryClassifier、BillImportPlanner

**Files:**
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/CategoryClassifier.kt`
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/BillImportPlanner.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/CategoryClassifierTest.kt`
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportPlannerTest.kt`

**Interfaces:**
- Consumes: Task 2 的 `BillModels`（`BillPlatform`、`BillDirection`、`BillRecord`、`ParsedBill`、`ImportScope`、`SkipReason`、`CategorySlot`、`PlannedImport`、`ImportPlan`）、Task 3 的解析产物 `BillRecord`、现有 `DateUtils.monthRange(month: YearMonth, zoneId: ZoneId = ...): Pair<Long, Long>`、`TxType`。
- Produces:
  - `object CategoryClassifier { fun classify(platform: BillPlatform, record: BillRecord): CategorySlot }`
  - `object BillImportPlanner { fun defaultScope(bill: ParsedBill, now: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()): ImportScope; fun plan(bill: ParsedBill, scope: ImportScope, existingRefs: Set<String>, now: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()): ImportPlan; internal fun buildNote(party: String, goods: String): String }`

- [ ] **Step 1: 写失败测试**

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/CategoryClassifierTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Test

/** 账单自动归类规则测试：关键词优先、支付宝分类直映射、平台交易类型规则与兜底。 */
class CategoryClassifierTest {
    private fun record(
        direction: BillDirection = BillDirection.EXPENSE,
        kind: String,
        party: String,
        goods: String
    ) = BillRecord(
        occurredAt = 0L,
        direction = direction,
        amountCents = 100L,
        kind = kind,
        party = party,
        goods = goods,
        status = "交易成功",
        orderId = "o1"
    )

    private fun classifyExpense(
        platform: BillPlatform = BillPlatform.WECHAT,
        kind: String = "商户消费",
        party: String,
        goods: String
    ) = CategoryClassifier.classify(platform, record(kind = kind, party = party, goods = goods))

    private fun classifyIncome(
        platform: BillPlatform = BillPlatform.WECHAT,
        kind: String,
        party: String,
        goods: String
    ) = CategoryClassifier.classify(platform, record(direction = BillDirection.INCOME, kind = kind, party = party, goods = goods))

    @Test
    fun expense_keywordRulesHitExpectedSlots() {
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "石家庄金融职业学院", goods = "食堂一楼麻辣烫"))
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "美团", goods = "谷粮湾鸭腿饭"))
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "抖音生活服务商家", goods = "小黄油美式(加浓)"))
        assertEquals(CategorySlot.TRANSPORT, classifyExpense(party = "燕达巴士", goods = "巴士乘车"))
        assertEquals(CategorySlot.TRANSPORT, classifyExpense(party = "滴滴出行", goods = "滴滴快车"))
        assertEquals(CategorySlot.DAILY, classifyExpense(party = "拼多多平台商户", goods = "维达抽纸"))
        assertEquals(CategorySlot.MEDICAL, classifyExpense(party = "石药大药房", goods = "药品"))
        // 真实账单文本（Sapphire Entertainment 的「小黑盒-商品购买」），注意不能用「游戏充值」——会被「日用」的“充值”关键词先命中
        assertEquals(CategorySlot.FUN, classifyExpense(party = "Sapphire Entertainment (HK) Co., Limited", goods = "小黑盒-商品购买"))
        assertEquals(CategorySlot.STUDY, classifyExpense(party = "图文快印", goods = "打印资料"))
        assertEquals(CategorySlot.SHOPPING, classifyExpense(party = "淘宝平台商户", goods = "匹克运动鞋"))
    }

    @Test
    fun expense_wechatKindRulesAndFallback() {
        assertEquals(CategorySlot.GIFT, classifyExpense(kind = "转账", party = "李文彬 (L.)", goods = "转账备注:微信转账"))
        assertEquals(CategorySlot.GIFT, classifyExpense(kind = "扫二维码付款", party = "雨水河", goods = "收款方备注:二维码收款"))
        // 关键词优先于交易类型规则：扫二维码付款给饭团 → 餐饮
        assertEquals(CategorySlot.FOOD, classifyExpense(kind = "扫二维码付款", party = "台湾饭团", goods = "收款方备注:二维码收款"))
        assertEquals(CategorySlot.OTHER_EXPENSE, classifyExpense(party = "独领美发", goods = "/"))
    }

    @Test
    fun expense_alipayKeywordOverridesAndCategoryMap() {
        // 关键词优先于支付宝自带分类：库迪咖啡被平台标为医疗健康、好想来零食乐园被标为教育培训
        assertEquals(CategorySlot.FOOD, classifyExpense(BillPlatform.ALIPAY, "医疗健康", "库迪咖啡", "【库迪咖啡】人气爆品10选1"))
        assertEquals(CategorySlot.FOOD, classifyExpense(BillPlatform.ALIPAY, "教育培训", "好想来零食乐园", "石家庄井陉县金融学院店"))
        assertEquals(CategorySlot.MEDICAL, classifyExpense(BillPlatform.ALIPAY, "医疗健康", "河北以岭医院", "医保支付(不含自费)"))
        // 支付宝自带分类直映射
        assertEquals(CategorySlot.STUDY, classifyExpense(BillPlatform.ALIPAY, "教育培训", "某考试中心", "报名费"))
        assertEquals(CategorySlot.FUN, classifyExpense(BillPlatform.ALIPAY, "文化休闲", "某茶室", "休闲服务"))
        assertEquals(CategorySlot.SHOPPING, classifyExpense(BillPlatform.ALIPAY, "数码电器", "某旗舰店", "数据线"))
        // 支付宝交易分类 == 商业服务 → 人情
        assertEquals(CategorySlot.GIFT, classifyExpense(BillPlatform.ALIPAY, "商业服务", "白泽", "收钱码收款"))
        assertEquals(CategorySlot.OTHER_EXPENSE, classifyExpense(BillPlatform.ALIPAY, "宠物", "力狼旗舰店", "狗粮"))
    }

    @Test
    fun income_keywordAndKindRules() {
        assertEquals(CategorySlot.REDPACKET, classifyIncome(kind = "微信红包", party = "李文彬", goods = "/"))
        assertEquals(CategorySlot.REDPACKET, classifyIncome(BillPlatform.ALIPAY, kind = "转账红包", party = "伟", goods = "转账"))
        assertEquals(CategorySlot.OTHER_INCOME, classifyIncome(kind = "转账", party = "李文彬 (L.)", goods = "转账备注:微信转账"))
        assertEquals(CategorySlot.SALARY, classifyIncome(kind = "转账", party = "某公司", goods = "工资"))
        assertEquals(CategorySlot.BONUS, classifyIncome(kind = "转账", party = "某公司", goods = "奖金"))
        assertEquals(CategorySlot.PARTTIME, classifyIncome(kind = "转账", party = "某同学", goods = "兼职报酬"))
        assertEquals(CategorySlot.INVEST, classifyIncome(kind = "转账", party = "某平台", goods = "理财收益"))
    }
}
```

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/BillImportPlannerTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** 导入计划纯函数测试：跳过优先级、去重、范围、备注与默认范围预选。 */
class BillImportPlannerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = millis(2026, 12, 31, 12, 0, 0)
    private val dec15 = millis(2026, 12, 15, 12, 0, 0)
    private val nov15 = millis(2026, 11, 15, 12, 0, 0)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int): Long =
        LocalDateTime.of(y, m, d, h, min, s).atZone(zone).toInstant().toEpochMilli()

    private fun record(
        direction: BillDirection = BillDirection.EXPENSE,
        amountCents: Long = 1500L,
        occurredAt: Long = dec15,
        kind: String = "商户消费",
        party: String = "美团",
        goods: String = "谷粮湾鸭腿饭",
        status: String = "支付成功",
        orderId: String = "w1"
    ) = BillRecord(occurredAt, direction, amountCents, kind, party, goods, status, orderId)

    private fun bill(
        platform: BillPlatform = BillPlatform.WECHAT,
        records: List<BillRecord>,
        rangeStart: Long? = millis(2026, 9, 30, 0, 0, 0),
        rangeEnd: Long? = millis(2026, 12, 31, 10, 52, 29)
    ) = ParsedBill(platform, rangeStart, rangeEnd, records)

    @Test
    fun plan_skipsByPriorityOrder() {
        val records = listOf(
            record(direction = BillDirection.INVALID, orderId = "bad-time"),           // 无效记录
            record(direction = BillDirection.NEUTRAL, orderId = "neutral"),            // 不计收支
            record(status = "已全额退款", orderId = "refunded"),                         // 关闭或已退款
            record(amountCents = 0L, orderId = "zero"),                                // 零金额
            record(occurredAt = 0L, direction = BillDirection.INVALID, orderId = ""),  // 无效时间优先于空单号
            record(orderId = ""),                                                      // 空单号 → 无效记录
            record(occurredAt = nov15, orderId = "out-of-month"),                      // 本月范围外
            record(orderId = "existing")                                               // 已导入过
        )
        val plan = BillImportPlanner.plan(bill(records = records), ImportScope.CURRENT_MONTH, setOf("wechat:existing"), now, zone)
        assertEquals(0, plan.items.size)
        assertEquals(8, plan.totalRecords)
        assertEquals(3, plan.skipped[SkipReason.INVALID])
        assertEquals(1, plan.skipped[SkipReason.NEUTRAL])
        assertEquals(1, plan.skipped[SkipReason.CLOSED_OR_REFUNDED])
        assertEquals(1, plan.skipped[SkipReason.ZERO_AMOUNT])
        assertEquals(1, plan.skipped[SkipReason.OUT_OF_SCOPE])
        assertEquals(1, plan.skipped[SkipReason.DUPLICATE])
    }

    @Test
    fun plan_duplicateOrderIdsInSameFileAreSkipped() {
        val records = listOf(record(orderId = "dup"), record(orderId = "dup"), record(orderId = "dup2"))
        val plan = BillImportPlanner.plan(bill(records = records), ImportScope.LAST_THREE_MONTHS, emptySet(), now, zone)
        assertEquals(2, plan.items.size)
        assertEquals(1, plan.skipped[SkipReason.DUPLICATE])
        assertEquals(listOf("wechat:dup", "wechat:dup2"), plan.items.map { it.importRef })
    }

    @Test
    fun plan_buildsPlannedItemsWithTotalsAndNotes() {
        val records = listOf(
            record(direction = BillDirection.EXPENSE, amountCents = 1500L, orderId = "e1", party = "美团", goods = "谷粮湾鸭腿饭"),
            record(direction = BillDirection.INCOME, amountCents = 52L, kind = "微信红包", party = "李文彬", goods = "/", orderId = "i1")
        )
        val plan = BillImportPlanner.plan(bill(records = records), ImportScope.LAST_THREE_MONTHS, emptySet(), now, zone)
        assertEquals(2, plan.items.size)
        val expense = plan.items[0]
        assertEquals(TxType.EXPENSE, expense.type)
        assertEquals(1500L, expense.amountCents)
        assertEquals(CategorySlot.FOOD, expense.slot)
        assertEquals("美团 · 谷粮湾鸭腿饭", expense.note)
        assertEquals("wechat:e1", expense.importRef)
        val income = plan.items[1]
        assertEquals(TxType.INCOME, income.type)
        assertEquals(CategorySlot.REDPACKET, income.slot)
        assertEquals("李文彬", income.note)
        assertEquals(1, plan.expenseCount)
        assertEquals(1500L, plan.expenseCents)
        assertEquals(1, plan.incomeCount)
        assertEquals(52L, plan.incomeCents)
        assertTrue(plan.skipped.isEmpty())
    }

    @Test
    fun plan_scopeControlsMonthFiltering() {
        val records = listOf(
            record(occurredAt = nov15, orderId = "nov"),
            record(occurredAt = dec15, orderId = "dec")
        )
        val lastThree = BillImportPlanner.plan(bill(records = records), ImportScope.LAST_THREE_MONTHS, emptySet(), now, zone)
        assertEquals(2, lastThree.items.size)
        val current = BillImportPlanner.plan(bill(records = records), ImportScope.CURRENT_MONTH, emptySet(), now, zone)
        assertEquals(listOf("wechat:dec"), current.items.map { it.importRef })
        assertEquals(1, current.skipped[SkipReason.OUT_OF_SCOPE])
    }

    @Test
    fun plan_alipayUsesAlipayRefPrefix() {
        val records = listOf(record(orderId = "20261230001"))
        val plan = BillImportPlanner.plan(
            bill(platform = BillPlatform.ALIPAY, records = records),
            ImportScope.LAST_THREE_MONTHS,
            emptySet(),
            now,
            zone
        )
        assertEquals("alipay:20261230001", plan.items.single().importRef)
    }

    @Test
    fun defaultScope_usesFileStartMonth() {
        val september = bill(records = emptyList(), rangeStart = millis(2026, 9, 30, 0, 0, 0))
        val december = bill(records = emptyList(), rangeStart = millis(2026, 12, 5, 0, 0, 0))
        val unknown = bill(records = emptyList(), rangeStart = null)
        assertEquals(ImportScope.LAST_THREE_MONTHS, BillImportPlanner.defaultScope(september, now, zone))
        assertEquals(ImportScope.CURRENT_MONTH, BillImportPlanner.defaultScope(december, now, zone))
        assertEquals(ImportScope.LAST_THREE_MONTHS, BillImportPlanner.defaultScope(unknown, now, zone))
    }

    @Test
    fun buildNote_joinsPartsIgnoresPlaceholdersAndTruncates() {
        assertEquals("美团 · 谷粮湾鸭腿饭", BillImportPlanner.buildNote("美团", "谷粮湾鸭腿饭"))
        assertEquals("李文彬", BillImportPlanner.buildNote("李文彬", "/"))
        assertEquals("独领美发", BillImportPlanner.buildNote("独领美发", ""))
        assertEquals("", BillImportPlanner.buildNote("", "/"))
        val longGoods = "很长".repeat(60)
        val note = BillImportPlanner.buildNote("商家", longGoods)
        assertEquals(80, note.length)
        assertTrue(note.endsWith("…"))
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.CategoryClassifierTest" --tests "com.zh.jianji.data.billimport.BillImportPlannerTest" --console=plain`
Expected: FAIL，报 `Unresolved reference: CategoryClassifier` / `BillImportPlanner`。

- [ ] **Step 3: 创建 `CategoryClassifier.kt`**

```kotlin
package com.zh.jianji.data.billimport

/** 账单自动归类：关键词规则优先，其次支付宝分类直映射与平台交易类型规则，最后兜底「其他」。 */
object CategoryClassifier {
    private data class KeywordRule(val slot: CategorySlot, val keywords: List<String>)

    /** 支出关键词规则，按顺序优先匹配（文本已转小写做子串包含）。 */
    private val expenseKeywordRules = listOf(
        KeywordRule(
            CategorySlot.FOOD,
            listOf(
                "食堂", "餐饮", "美团", "饿了么", "麻辣烫", "饭团", "生煎", "炸串", "汉堡", "小火锅",
                "鸭腿饭", "螺蛳粉", "米线", "面馆", "烤鸭", "热卤", "烤面筋", "咖啡", "luckin", "库迪",
                "蜜雪", "奶茶", "海鲜", "冒烤鸭", "谷粮湾", "炖顿湘", "塔斯汀", "肯德基", "美式", "零食", "饭"
            )
        ),
        KeywordRule(
            CategorySlot.TRANSPORT,
            listOf("燕达巴士", "滴滴", "12306", "中铁网络", "地铁", "公交", "停车", "出行", "巴士", "顺风车", "打车", "高铁", "火车", "乘车")
        ),
        KeywordRule(
            CategorySlot.DAILY,
            listOf(
                "超市", "拼多多", "日用", "纸巾", "抽纸", "厕纸", "维达", "金源超市", "永辉", "罗森",
                "赵一鸣", "便利店", "小店", "百货", "京东七鲜", "洗衣", "热水", "充值"
            )
        ),
        KeywordRule(CategorySlot.MEDICAL, listOf("医院", "药房", "药店", "医疗", "诊所", "卫健")),
        KeywordRule(CategorySlot.FUN, listOf("小黑盒", "电影", "游戏", "娱乐", "ktv", "网吧")),
        KeywordRule(CategorySlot.STUDY, listOf("图文", "打印", "书店", "文具", "学费", "课程")),
        KeywordRule(CategorySlot.SHOPPING, listOf("淘宝", "京东", "抖音", "唯品会", "匹克", "服饰", "鞋"))
    )

    /** 支付宝自带交易分类 → 分类槽位（关键词未命中时使用）。 */
    private val alipayCategoryMap = mapOf(
        "餐饮美食" to CategorySlot.FOOD,
        "日用百货" to CategorySlot.DAILY,
        "交通出行" to CategorySlot.TRANSPORT,
        "医疗健康" to CategorySlot.MEDICAL,
        "服饰装扮" to CategorySlot.SHOPPING,
        "数码电器" to CategorySlot.SHOPPING,
        "文化休闲" to CategorySlot.FUN,
        "教育培训" to CategorySlot.STUDY
    )

    /** 微信按交易类型判为「人情」的类型。 */
    private val wechatGiftKinds = setOf("转账", "群收款", "扫二维码付款", "微信红包")

    /** 收入关键词规则，按顺序匹配。 */
    private val incomeKeywordRules = listOf(
        KeywordRule(CategorySlot.REDPACKET, listOf("红包")),
        KeywordRule(CategorySlot.SALARY, listOf("工资", "薪资")),
        KeywordRule(CategorySlot.BONUS, listOf("奖金")),
        KeywordRule(CategorySlot.PARTTIME, listOf("兼职")),
        KeywordRule(CategorySlot.INVEST, listOf("理财", "收益", "利息"))
    )

    /** 为一条账单记录归类：文本 = 交易类型/分类 + 交易对方 + 商品说明，转小写后匹配。 */
    fun classify(platform: BillPlatform, record: BillRecord): CategorySlot {
        val text = "${record.kind} ${record.party} ${record.goods}".lowercase()
        return if (record.direction == BillDirection.INCOME) {
            classifyIncome(platform, record.kind, text)
        } else {
            classifyExpense(platform, record.kind, text)
        }
    }

    private fun classifyExpense(platform: BillPlatform, kind: String, text: String): CategorySlot {
        expenseKeywordRules.forEach { rule ->
            if (rule.keywords.any { text.contains(it) }) return rule.slot
        }
        if (platform == BillPlatform.ALIPAY) {
            alipayCategoryMap[kind]?.let { return it }
        }
        if (platform == BillPlatform.WECHAT && kind in wechatGiftKinds) return CategorySlot.GIFT
        if (platform == BillPlatform.ALIPAY && kind == "商业服务") return CategorySlot.GIFT
        return CategorySlot.OTHER_EXPENSE
    }

    private fun classifyIncome(platform: BillPlatform, kind: String, text: String): CategorySlot {
        incomeKeywordRules.forEach { rule ->
            if (rule.keywords.any { text.contains(it) }) return rule.slot
        }
        if (platform == BillPlatform.WECHAT && kind == "微信红包") return CategorySlot.REDPACKET
        return CategorySlot.OTHER_INCOME
    }
}
```

- [ ] **Step 4: 创建 `BillImportPlanner.kt`**

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.DateUtils
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** 纯函数导入计划：过滤、范围、去重、归类、备注拼接与汇总。 */
object BillImportPlanner {
    /** 命中任一关键字即判定为关闭 / 退款 / 失败的交易状态。 */
    private val badStatusKeywords = listOf("交易关闭", "已全额退款", "对方已退还", "还款失败", "交易失败", "已取消")

    /** 备注最大长度（字符数）。 */
    private const val MAX_NOTE_LENGTH = 80

    /** 默认导入范围：文件起始时间落在当前自然月 → 本月；否则（或读不到）→ 最近三月。 */
    fun defaultScope(
        bill: ParsedBill,
        now: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportScope {
        val start = bill.rangeStart ?: return ImportScope.LAST_THREE_MONTHS
        val startMonth = YearMonth.from(Instant.ofEpochMilli(start).atZone(zoneId).toLocalDate())
        val currentMonth = YearMonth.from(Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate())
        return if (startMonth == currentMonth) ImportScope.CURRENT_MONTH else ImportScope.LAST_THREE_MONTHS
    }

    /** 生成导入计划；existingRefs 为库内全部已有 importRef（含已软删除账单）。 */
    fun plan(
        bill: ParsedBill,
        scope: ImportScope,
        existingRefs: Set<String>,
        now: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportPlan {
        val currentMonth = YearMonth.from(Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate())
        val (monthStart, monthEnd) = DateUtils.monthRange(currentMonth, zoneId)
        val skipped = LinkedHashMap<SkipReason, Int>()
        fun skip(reason: SkipReason) {
            skipped[reason] = (skipped[reason] ?: 0) + 1
        }
        val seenRefs = HashSet<String>()
        val items = ArrayList<PlannedImport>()
        for (record in bill.records) {
            if (record.direction == BillDirection.INVALID) {
                skip(SkipReason.INVALID)
                continue
            }
            if (record.direction == BillDirection.NEUTRAL) {
                skip(SkipReason.NEUTRAL)
                continue
            }
            if (badStatusKeywords.any { record.status.contains(it) }) {
                skip(SkipReason.CLOSED_OR_REFUNDED)
                continue
            }
            if (record.amountCents <= 0L) {
                skip(SkipReason.ZERO_AMOUNT)
                continue
            }
            if (record.orderId.isBlank()) {
                skip(SkipReason.INVALID)
                continue
            }
            if (scope == ImportScope.CURRENT_MONTH && (record.occurredAt < monthStart || record.occurredAt >= monthEnd)) {
                skip(SkipReason.OUT_OF_SCOPE)
                continue
            }
            val importRef = "${bill.platform.refPrefix}:${record.orderId}"
            if (importRef in existingRefs || !seenRefs.add(importRef)) {
                skip(SkipReason.DUPLICATE)
                continue
            }
            val type = if (record.direction == BillDirection.EXPENSE) TxType.EXPENSE else TxType.INCOME
            items.add(
                PlannedImport(
                    type = type,
                    amountCents = record.amountCents,
                    occurredAt = record.occurredAt,
                    slot = CategoryClassifier.classify(bill.platform, record),
                    note = buildNote(record.party, record.goods),
                    importRef = importRef
                )
            )
        }
        val expenseItems = items.filter { it.type == TxType.EXPENSE }
        val incomeItems = items.filter { it.type == TxType.INCOME }
        return ImportPlan(
            scope = scope,
            totalRecords = bill.records.size,
            items = items,
            expenseCount = expenseItems.size,
            expenseCents = expenseItems.sumOf { it.amountCents },
            incomeCount = incomeItems.size,
            incomeCents = incomeItems.sumOf { it.amountCents },
            skipped = skipped
        )
    }

    /** 备注 = 交易对方 · 商品/商品说明；空值或 "/" 忽略，超过 80 字符截断为前 79 字符 + "…"。 */
    internal fun buildNote(party: String, goods: String): String {
        val parts = listOf(party, goods).map { it.trim() }.filter { it.isNotEmpty() && it != "/" }
        val joined = parts.joinToString(" · ")
        return if (joined.length <= MAX_NOTE_LENGTH) joined else joined.take(MAX_NOTE_LENGTH - 1) + "…"
    }
}
```

- [ ] **Step 5: 运行测试确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.CategoryClassifierTest" --tests "com.zh.jianji.data.billimport.BillImportPlannerTest" --console=plain`
Expected: PASS。

---

### Task 5: 导入仓储与依赖注入 —— CategoryResolver、BillImportRepository、AppContainer、ProfileViewModel

**Files:**
- Create: `app/src/main/kotlin/com/zh/jianji/data/billimport/BillImportRepository.kt`（内含 `ResolvedCategory`、`CategoryResolver`、`BillImportRepository`）
- Modify: `app/src/main/kotlin/com/zh/jianji/di/AppContainer.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/ui/profile/ProfileViewModel.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/ui/profile/ProfileScreen.kt`（仅 ViewModel 工厂构造参数，UI 在 Task 6）
- Test: `app/src/test/kotlin/com/zh/jianji/data/billimport/CategoryResolverTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `TransactionDao.getAllImportRefs()`、`AccountDao.getAnyById(id)`、`CategoryDao.getActiveForBackup()`、`CategoryDao.maxSortOrder(type)`、`CategoryDao.insert`、`AppDatabase.withTransaction`、`DefaultData.otherCategory(type, sortOrder, now)`、`DefaultData.Keys`；Task 2 的 `BillModels`；Task 3 的 `BillImportParser.parse(bytes)`；Task 4 的 `BillImportPlanner.plan/defaultScope`。
- Produces:
  - `internal data class ResolvedCategory(id, name, emoji, colorHex, needCreate = false)`
  - `internal object CategoryResolver { fun resolve(activeCategories: List<CategoryEntity>): Map<CategorySlot, ResolvedCategory> }`
  - `class BillImportRepository(database: AppDatabase) { suspend fun prepare(bytes: ByteArray): BillImportPrepareResult; fun preview(session: BillImportSession, scope: ImportScope): BillImportPreview; suspend fun commit(session: BillImportSession, scope: ImportScope): ImportOutcome }`
  - `AppContainer.billImportRepository: BillImportRepository`
  - `ProfileViewModel(backupRepo, settingsRepo, billImportRepo)` + `suspend fun prepareBillImport(bytes: ByteArray): BillImportPrepareResult`、`fun previewBillImport(session: BillImportSession, scope: ImportScope): BillImportPreview`、`suspend fun commitBillImport(session: BillImportSession, scope: ImportScope): ImportOutcome`

- [ ] **Step 1: 写失败测试**

创建 `app/src/test/kotlin/com/zh/jianji/data/billimport/CategoryResolverTest.kt`：

```kotlin
package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分类槽位解析回退链测试（spec 第 7.3 节）。 */
class CategoryResolverTest {
    private val now = 1_000L

    @Test
    fun resolve_usesBuiltInCategoryWhenAvailable() {
        val resolved = CategoryResolver.resolve(DefaultData.categories(now))
        val food = resolved.getValue(CategorySlot.FOOD)
        assertEquals(Ids.stable(DefaultData.Keys.EXPENSE_FOOD), food.id)
        assertEquals("餐饮", food.name)
        assertFalse(food.needCreate)
        assertTrue(resolved.keys.containsAll(CategorySlot.entries))
        val redpacket = resolved.getValue(CategorySlot.REDPACKET)
        assertEquals(Ids.stable(DefaultData.Keys.INCOME_REDPACKET), redpacket.id)
    }

    @Test
    fun resolve_fallsBackToOtherThenMinSortOrder() {
        // 餐饮、医疗被归档：回退到同类型「其他」
        val archived = DefaultData.categories(now).map { category ->
            if (category.id == CategorySlot.FOOD.builtInId || category.id == CategorySlot.MEDICAL.builtInId) {
                category.copy(archived = true)
            } else category
        }
        val resolved = CategoryResolver.resolve(archived)
        val otherId = CategorySlot.OTHER_EXPENSE.builtInId
        assertEquals(otherId, resolved.getValue(CategorySlot.FOOD).id)
        assertEquals("其他", resolved.getValue(CategorySlot.MEDICAL).name)

        // 连「其他」也归档：回退到该类型 sortOrder 最小的可用分类（交通，sortOrder=2）
        val withoutOther = archived.map { category ->
            if (category.id == otherId) category.copy(archived = true) else category
        }
        val resolved2 = CategoryResolver.resolve(withoutOther)
        assertEquals(CategorySlot.TRANSPORT.builtInId, resolved2.getValue(CategorySlot.FOOD).id)
    }

    @Test
    fun resolve_rebuildsOtherWhenNoUsableCategoryOfType() {
        // 只剩收入分类：支出槽位全部标记为需要重建内置「其他」
        val incomeOnly = DefaultData.categories(now).filter { it.type == TxType.INCOME }
        val resolved = CategoryResolver.resolve(incomeOnly)
        val food = resolved.getValue(CategorySlot.FOOD)
        assertEquals(CategorySlot.OTHER_EXPENSE.builtInId, food.id)
        assertTrue(food.needCreate)
        assertEquals("其他", food.name)
        assertEquals("📦", food.emoji)
        assertEquals("#8D8D8D", food.colorHex)
        // 收入槽位仍正常命中
        val redpacket = resolved.getValue(CategorySlot.REDPACKET)
        assertFalse(redpacket.needCreate)
        assertEquals("红包", redpacket.name)
    }

    @Test
    fun resolve_ignoresDeletedCategoryInSnapshot() {
        // 即使快照里混入已删除分类（getActiveForBackup 本应过滤），也不应命中
        val withDeleted = DefaultData.categories(now).map { category ->
            if (category.id == CategorySlot.FOOD.builtInId) category.copy(deleted = true) else category
        }
        val resolved = CategoryResolver.resolve(withDeleted)
        assertEquals(CategorySlot.OTHER_EXPENSE.builtInId, resolved.getValue(CategorySlot.FOOD).id)
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --tests "com.zh.jianji.data.billimport.CategoryResolverTest" --console=plain`
Expected: FAIL，报 `Unresolved reference: CategoryResolver`。

- [ ] **Step 3: 创建 `BillImportRepository.kt`**

```kotlin
package com.zh.jianji.data.billimport

import androidx.room.withTransaction
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.AppDatabase
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids

/** 分类槽位解析结果：预览与写入共用的分类快照项；needCreate 表示需重建内置「其他」。 */
internal data class ResolvedCategory(
    val id: String,
    val name: String,
    val emoji: String,
    val colorHex: String,
    val needCreate: Boolean = false
)

/** 分类槽位 → 可用分类解析（spec 第 7.3 节）：命中内置 → 同类型「其他」→ 最小 sortOrder → 重建内置「其他」。 */
internal object CategoryResolver {
    /** activeCategories 为未删除分类（可含归档），内部过滤归档、已删除与类型。 */
    fun resolve(activeCategories: List<CategoryEntity>): Map<CategorySlot, ResolvedCategory> {
        val usable = activeCategories.filter { !it.archived && !it.deleted }
        val byId = usable.associateBy { it.id }
        fun fallback(type: TxType): ResolvedCategory {
            val otherKey = if (type == TxType.EXPENSE) DefaultData.Keys.EXPENSE_OTHER else DefaultData.Keys.INCOME_OTHER
            val otherId = Ids.stable(otherKey)
            byId[otherId]?.takeIf { it.type == type }?.let { return it.toResolved() }
            usable.filter { it.type == type }.minByOrNull { it.sortOrder }?.let { return it.toResolved() }
            return if (type == TxType.EXPENSE) {
                ResolvedCategory(otherId, "其他", "📦", "#8D8D8D", needCreate = true)
            } else {
                ResolvedCategory(otherId, "其他", "✨", "#8D8D8D", needCreate = true)
            }
        }
        return CategorySlot.entries.associateWith { slot ->
            byId[slot.builtInId]?.takeIf { it.type == slot.type }?.toResolved() ?: fallback(slot.type)
        }
    }

    private fun CategoryEntity.toResolved() = ResolvedCategory(id, name, emoji, colorHex)
}

/** 账单导入仓储：解析文件、生成预览、确认后单事务写入。 */
class BillImportRepository(private val database: AppDatabase) {

    /** 解析文件并组装导入会话（查重集合、分类与账户快照），返回默认范围下的预览。 */
    suspend fun prepare(bytes: ByteArray): BillImportPrepareResult {
        val parsed = BillImportParser.parse(bytes)
        if (parsed is ParseResult.Failure) return BillImportPrepareResult.Failure(parsed.message)
        val bill = (parsed as ParseResult.Success).bill
        val existingRefs = database.transactionDao().getAllImportRefs().toSet()
        val activeCategories = database.categoryDao().getActiveForBackup()
        val account = database.accountDao().getAnyById(Ids.stable(bill.platform.accountKey))
        val willCreate = account == null || account.deleted
        val session = BillImportSession(
            bill = bill,
            existingRefs = existingRefs,
            activeCategories = activeCategories,
            accountName = if (willCreate) bill.platform.displayName else account!!.name,
            accountEmoji = if (willCreate) bill.platform.defaultEmoji else account!!.emoji,
            accountWillCreate = willCreate
        )
        val scope = BillImportPlanner.defaultScope(bill)
        return BillImportPrepareResult.Ready(session, scope, preview(session, scope))
    }

    /** 按指定范围生成预览（纯计算，不访问数据库；切换范围只走这里）。 */
    fun preview(session: BillImportSession, scope: ImportScope): BillImportPreview {
        val plan = BillImportPlanner.plan(session.bill, scope, session.existingRefs)
        val resolved = CategoryResolver.resolve(session.activeCategories)
        val categoryRows = plan.items
            .groupBy { it.type to resolved.getValue(it.slot) }
            .map { (key, items) ->
                PreviewCategoryRow(
                    categoryId = key.second.id,
                    name = key.second.name,
                    emoji = key.second.emoji,
                    colorHex = key.second.colorHex,
                    type = key.first,
                    count = items.size,
                    cents = items.sumOf { it.amountCents }
                )
            }
            .sortedWith(compareByDescending<PreviewCategoryRow> { it.cents }.thenBy { it.name })
        val skippedStats = SkipReason.entries.mapNotNull { reason ->
            plan.skipped[reason]?.takeIf { it > 0 }?.let { SkippedStat(reason, it) }
        }
        return BillImportPreview(
            platform = session.bill.platform,
            rangeStart = session.bill.rangeStart,
            rangeEnd = session.bill.rangeEnd,
            scope = scope,
            totalRecords = plan.totalRecords,
            importCount = plan.items.size,
            expenseCount = plan.expenseCount,
            expenseCents = plan.expenseCents,
            incomeCount = plan.incomeCount,
            incomeCents = plan.incomeCents,
            categoryRows = categoryRows,
            skipped = skippedStats,
            account = PreviewAccount(session.accountName, session.accountEmoji, session.accountWillCreate)
        )
    }

    /** 确认写入：单事务内重新读取快照、准备账户与分类、去重后批量插入。 */
    suspend fun commit(session: BillImportSession, scope: ImportScope): ImportOutcome {
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val txDao = database.transactionDao()
            val categoryDao = database.categoryDao()
            val accountDao = database.accountDao()
            // 重新读取快照，防止预览期间数据变化
            val existingRefs = txDao.getAllImportRefs().toSet()
            val resolved = CategoryResolver.resolve(categoryDao.getActiveForBackup())
            // 该类型没有任何可用分类时，用稳定 ID 重建内置「其他」
            resolved.values.filter { it.needCreate }.distinctBy { it.id }.forEach { ref ->
                val type = if (ref.id == Ids.stable(DefaultData.Keys.EXPENSE_OTHER)) TxType.EXPENSE else TxType.INCOME
                categoryDao.insert(DefaultData.otherCategory(type, categoryDao.maxSortOrder(type) + 1, now))
            }
            // 目标账户：存在且未删则必要时恢复启用；不存在或已删则用稳定 ID 重建（保留原有余额/排序/创建时间）
            val accountId = Ids.stable(session.bill.platform.accountKey)
            val existingAccount = accountDao.getAnyById(accountId)
            val accountName: String
            if (existingAccount != null && !existingAccount.deleted) {
                accountName = existingAccount.name
                if (existingAccount.archived) {
                    accountDao.insert(existingAccount.copy(archived = false, updatedAt = now))
                }
            } else {
                accountName = session.bill.platform.displayName
                accountDao.insert(
                    AccountEntity(
                        id = accountId,
                        name = accountName,
                        emoji = session.bill.platform.defaultEmoji,
                        initialBalanceCents = existingAccount?.initialBalanceCents ?: 0L,
                        sortOrder = existingAccount?.sortOrder ?: (accountDao.maxSortOrder() + 1),
                        archived = false,
                        createdAt = existingAccount?.createdAt ?: now,
                        updatedAt = now,
                        deleted = false
                    )
                )
            }
            // 以最新快照重新生成计划；预览后新入库而被剔除的条数计入 duplicateCount
            val previewPlan = BillImportPlanner.plan(session.bill, scope, session.existingRefs)
            val plan = BillImportPlanner.plan(session.bill, scope, existingRefs)
            val duplicateCount = previewPlan.items.count { it.importRef in existingRefs }
            val entities = plan.items.map { item ->
                TransactionEntity(
                    id = Ids.newId(),
                    type = item.type,
                    amountCents = item.amountCents,
                    categoryId = resolved.getValue(item.slot).id,
                    accountId = accountId,
                    toAccountId = null,
                    note = item.note,
                    occurredAt = item.occurredAt,
                    createdAt = now,
                    updatedAt = now,
                    deleted = false,
                    importRef = item.importRef
                )
            }
            if (entities.isNotEmpty()) txDao.insertAll(entities)
            ImportOutcome(
                platform = session.bill.platform,
                accountName = accountName,
                insertedCount = entities.size,
                duplicateCount = duplicateCount
            )
        }
    }
}
```

- [ ] **Step 4: 修改 `AppContainer.kt`**

新增 import `com.zh.jianji.data.billimport.BillImportRepository`，并在 `val backupRepository = BackupRepository(database)` 下方新增：

```kotlin
    val billImportRepository = BillImportRepository(database)
```

- [ ] **Step 5: 修改 `ProfileViewModel.kt` 与 `ProfileScreen.kt` 工厂**

`ProfileViewModel.kt` 整体替换为（保留原有导出/导入备份与主题逻辑，新增三个账单导入方法）：

```kotlin
package com.zh.jianji.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zh.jianji.data.backup.ImportResult
import com.zh.jianji.data.billimport.BillImportPreview
import com.zh.jianji.data.billimport.BillImportPrepareResult
import com.zh.jianji.data.billimport.BillImportRepository
import com.zh.jianji.data.billimport.BillImportSession
import com.zh.jianji.data.billimport.ImportOutcome
import com.zh.jianji.data.billimport.ImportScope
import com.zh.jianji.data.repo.BackupRepository
import com.zh.jianji.data.repo.SettingsRepository
import com.zh.jianji.data.repo.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val backupRepo: BackupRepository,
    private val settingsRepo: SettingsRepository,
    private val billImportRepo: BillImportRepository
) : ViewModel() {
    val themeMode: StateFlow<ThemeMode> = settingsRepo.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    suspend fun exportJson(): String = backupRepo.exportJson()

    suspend fun importJson(raw: String): ImportResult = backupRepo.importJson(raw)

    /** 解析账单文件并生成默认范围预览。 */
    suspend fun prepareBillImport(bytes: ByteArray): BillImportPrepareResult = billImportRepo.prepare(bytes)

    /** 按所选范围重算预览（纯计算，不重新解析文件）。 */
    fun previewBillImport(session: BillImportSession, scope: ImportScope): BillImportPreview =
        billImportRepo.preview(session, scope)

    /** 确认导入。 */
    suspend fun commitBillImport(session: BillImportSession, scope: ImportScope): ImportOutcome =
        billImportRepo.commit(session, scope)
}
```

`ProfileScreen.kt` 仅把 ViewModel 工厂里的创建语句改为（其余不动，UI 见 Task 6）：

```kotlin
        initializer {
            ProfileViewModel(container.backupRepository, container.settingsRepository, container.billImportRepository)
        }
```

- [ ] **Step 6: 运行测试与编译确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest --console=plain`
Expected: PASS（新增 CategoryResolverTest 与既有 25+ 用例全部通过；主代码含 ProfileViewModel/ProfileScreen 编译通过）。

---

### Task 6: 导入预览弹窗与「我的」页入口 —— BillImportSheet、ProfileScreen

**Files:**
- Create: `app/src/main/kotlin/com/zh/jianji/ui/profile/BillImportSheet.kt`
- Modify: `app/src/main/kotlin/com/zh/jianji/ui/profile/ProfileScreen.kt`

**Interfaces:**
- Consumes: Task 2/5 的 `BillImportPreview`、`BillImportSession`、`ImportScope`、`BillImportPrepareResult`；现有 `PillTabs`、`EmojiBadge`、`parseHexColor`、`Money.format`、`jianJiColors`、`SettingRow`、`SectionCard`。
- Produces:
  - `internal const val MAX_BILL_FILE_BYTES = 20 * 1024 * 1024`
  - `internal fun readBillBytes(stream: InputStream): ByteArray`
  - `data class BillImportUiState(session: BillImportSession, scope: ImportScope, preview: BillImportPreview, submitting: Boolean = false)`
  - `@Composable fun BillImportSheet(state: BillImportUiState, onScopeChange: (ImportScope) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit)`

- [ ] **Step 1: 创建 `BillImportSheet.kt`**

```kotlin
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
import com.zh.jianji.data.billimport.ImportScope
import com.zh.jianji.ui.components.EmojiBadge
import com.zh.jianji.ui.components.PillTabs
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
    val scope: ImportScope,
    val preview: BillImportPreview,
    val submitting: Boolean = false
)

/** 导入预览底部弹窗：范围切换、汇总、分类分布、跳过统计、目标账户与确认按钮。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillImportSheet(
    state: BillImportUiState,
    onScopeChange: (ImportScope) -> Unit,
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
            // 标题与文件范围
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${preview.platform.displayName}账单导入", style = MaterialTheme.typography.titleLarge)
                formatFileRange(preview.rangeStart, preview.rangeEnd)?.let { range ->
                    Text(
                        "文件范围 $range",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 导入范围切换：只重算预览，不重新解析
            PillTabs(
                labels = ImportScope.entries.map { it.label },
                selectedIndex = state.scope.ordinal,
                onSelect = { if (!state.submitting) onScopeChange(ImportScope.entries[it]) }
            )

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

/** 文件范围展示为 "yyyy-MM-dd ~ yyyy-MM-dd"，任一缺失返回 null。 */
private fun formatFileRange(start: Long?, end: Long?): String? {
    if (start == null || end == null) return null
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val s = Instant.ofEpochMilli(start).atZone(zone).format(formatter)
    val e = Instant.ofEpochMilli(end).atZone(zone).format(formatter)
    return "$s ~ $e"
}
```

- [ ] **Step 2: 修改 `ProfileScreen.kt`（四处）**

1）顶部 import 新增两行（放在已有 `androidx.compose.material.icons.rounded.*` 与 `com.zh.jianji.data.*` import 区域内）：

```kotlin
import androidx.compose.material.icons.rounded.ReceiptLong
import com.zh.jianji.data.billimport.BillImportPrepareResult
```

2）状态声明：在 `var pendingImportRaw by remember { mutableStateOf<String?>(null) }` 下方新增：

```kotlin
    var billImport by remember { mutableStateOf<BillImportUiState?>(null) }
```

3）文件选择器：在 `importLauncher` 定义之后新增（`scope`、`context`、`toast`、`vm` 均为已有局部变量）：

```kotlin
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
```

4）「数据」分区入口行：把 `item(key = "data")` 块内 `SectionCard` 的第一个 `SettingRow`（导出备份）之前插入新行与分隔线，即 `SectionCard {` 之后先放：

```kotlin
                SettingRow(
                    icon = Icons.Rounded.ReceiptLong,
                    title = "导入微信/支付宝账单",
                    subtitle = "选择微信 xlsx 或支付宝 csv 账单，自动分类去重",
                    onClick = { billImportLauncher.launch(arrayOf("*/*")) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 14.dp))
```

5）弹窗挂载：在文件末尾 `pendingImportRaw?.let { ... }` 块之后新增：

```kotlin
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
```

- [ ] **Step 3: 编译与单测确认通过**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL，全部单测通过，生成 `app/build/outputs/apk/debug/app-debug.apk`。

---

### Task 7: 端到端验收与发布包

**Files:**
- 无主代码改动（若 E2E 暴露问题，回到对应任务修正并重跑单测）
- 产出：`dist/简记-v1.0.0.apk`（由 `app/build/outputs/apk/release/app-release.apk` 复制覆盖）

**Interfaces:**
- Consumes: Task 1–6 全部产物；真实账单文件 `C:\Users\Zhang\Desktop\微信支付账单流水文件(20260930-20261231)_20261231105229.xlsx` 与 `C:\Users\Zhang\Desktop\支付宝交易明细(20260930-20261231).csv`；旧版发布包 `dist/简记-v1.0.0.apk`（v1 数据库）。
- Produces: 端到端验证结论与更新后的 `dist/简记-v1.0.0.apk`。

**环境与工具（沿用既有约定）：**

- adb：`D:/SoftWare/AndroidSdk/platform-tools/adb.exe`；模拟器：`D:/SoftWare/AndroidSdk/emulator/emulator.exe`；AVD：`Medium_Phone_API_37.0`。
- 启动模拟器（必须分离启动）：
  `MSYS_NO_PATHCONV=1 cmd.exe /c start "" "D:\SoftWare\AndroidSdk\emulator\emulator.exe" -avd Medium_Phone_API_37.0 -no-boot-anim -no-audio -no-snapshot-save`
  等待开机：`adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done; echo BOOTED'`
- 界面元素定位：`adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml /tmp/ui.xml`，按文本 grep 节点 bounds 后取中心坐标点击（`adb shell input tap x y`）；屏幕 1080x2400，底部 Tab 坐标（首页 122,2226 / 账单 401,2226 / 统计 676,2226 / 我的 948,2226）。
- 数据库检查：调试包可 `adb exec-out run-as com.zh.jianji cat databases/jianji.db > /tmp/jianji.db`（连同 `jianji.db-wal`、`jianji.db-shm` 一并导出），用 Write 工具写 `C:\Users\Zhang\AppData\Local\Temp\jianji_check_db.py` 后 `PYTHONIOENCODING=utf-8 python ...` 检查。

- [ ] **Step 1: 运行全量单测并构建 debug 包**

Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 2: 启动模拟器并验证 v1 → v2 数据库迁移**

1. 启动模拟器并等待 `BOOTED`；先清理旧应用：`adb uninstall com.zh.jianji`（若未安装会报错，忽略）。
2. 安装旧版（v1 数据库）：`adb install -r "dist/简记-v1.0.0.apk"`，启动应用，用首页键盘记一笔支出（例如输入 `12.5` 后点保存），确认保存成功。
3. 覆盖安装新调试包（同签名，保留数据）：`adb install -r app/build/outputs/apk/debug/app-debug.apk`。
4. 启动应用确认不崩溃，随后导出数据库并检查：`PRAGMA user_version == 2`；`transactions` 表列含 `importRef`；旧版记录的那笔 `12.5` 账单仍在；`categories`/`accounts` 数量与旧版一致（16 个分类、4 个账户，未重复 seed）。
5. 记录检查结果后清理环境：`adb uninstall com.zh.jianji`，再全新安装新调试包 `adb install app/build/outputs/apk/debug/app-debug.apk`，进入下一步（保证基线数字不被迁移测试数据污染）。

- [ ] **Step 3: 真实账单端到端验收（全新数据库，数字对照 spec 12.2）**

1. 推送两份真实账单：
   `adb push "C:/Users/Zhang/Desktop/微信支付账单流水文件(20260930-20261231)_20261231105229.xlsx" /sdcard/Download/`
   `adb push "C:/Users/Zhang/Desktop/支付宝交易明细(20260930-20261231).csv" /sdcard/Download/`
2. 打开 App → 底部「我的」→「导入微信/支付宝账单」→ 文件选择器中选微信 xlsx。预期弹窗：标题「微信账单导入」，副标题「文件范围 2026-09-30 ~ 2026-12-31」，默认选中「最近三月账单」：将导入 152 笔；支出 114 笔 ¥2,399.75；收入 38 笔 ¥385.89；分类分布按金额降序为 人情 ¥1,268.51、餐饮 ¥362.65、其他(收) ¥358.03、交通 ¥277.80、日用 ¥258.13、医疗 ¥138.68、购物 ¥45.19、其他(支) ¥38.60、红包 ¥27.86、娱乐 ¥10.19（以笔数/金额核对）；跳过：`不计收支 7 笔 · 关闭或已退款 7 笔`；目标账户「将记入「微信」账户」。
3. 切到「本月账单」：将导入 55 笔；支出 43 笔 ¥793.60；收入 12 笔 ¥168.92；跳过含「非本月 97 笔」。点「确认导入 55 笔」→ Toast「已导入 55 笔账单」。
4. 核对：统计页 2026 年 12 月支出 ¥793.60、收入 ¥168.92；账户页「微信」余额为 -¥624.68；账单页可见备注形如「美团 · …」的 12 月记录。
5. 再次「导入微信/支付宝账单」选同一 xlsx：默认「最近三月账单」，此行时刻应显示：跳过含「已导入过（重复） 55 笔」，将导入 97 笔；确认导入 → Toast「已导入 97 笔账单」。此时微信账户共 152 笔流水。
6. 选支付宝 csv：默认「最近三月账单」：将导入 192 笔；支出 181 笔 ¥1,887.26；收入 11 笔 ¥64.29；跳过：`不计收支 9 笔 · 关闭或已退款 4 笔 · 零金额 3 笔`；目标账户「将记入「支付宝」账户」。确认导入 → Toast「已导入 192 笔账单」。
7. 再次选同一支付宝 csv：将导入 0 笔，全部计入「已导入过（重复） 192 笔」，按钮禁用并显示「没有可导入的新账单」；取消关闭。
8. 用 `jianji_check_db.py` 核对最终数据库：`importRef` 非空 344 条（wechat 152 + alipay 192）；微信净额 = 385.89 − 2,399.75 = -2013.86 元；支付宝净额 = 64.29 − 1,887.26 = -1822.97 元；12 月全口径（两平台合并）支出 100 笔 ¥1,421.18、收入 18 笔 ¥184.69。

- [ ] **Step 4: 备份往返与去重联动验证**

1. 「我的 → 导出备份」保存到默认位置，`adb shell ls /sdcard/Download` 找到 `jianji-backup-20261231.json`，`adb pull` 后用 python 检查每笔导入账单 JSON 中含 `"importRef": "wechat:…"` / `"alipay:…"`。
2. 「我的 → 导入备份」选择该 JSON → 确认覆盖 → Toast「导入成功：…344 笔账单…」。
3. 再次选择微信 xlsx → 预览仍全部判重（将导入 0 笔），证明备份恢复保留了 `importRef` 去重信息。

- [ ] **Step 5: 关闭模拟器并构建 release 包更新 dist**

1. `adb emu kill` 关闭模拟器。
2. Run: `cd /d/workSpace/Project/JianJi && JAVA_HOME="/c/Program Files/Java/jdk-17" ./gradlew :app:testDebugUnitTest :app:assembleRelease --console=plain`
   Expected: BUILD SUCCESSFUL。
3. 复制产物覆盖：`cp app/build/outputs/apk/release/app-release.apk "dist/简记-v1.0.0.apk"`，确认文件时间戳已更新。
4. 向用户汇报：单测结果、E2E 基线核对结果、迁移验证结果、`dist/简记-v1.0.0.apk` 已更新。

---

## 自审记录（写计划后核对）

1. **Spec 覆盖**：
   - §4.1 文件形态/上限/zip 解包/xlsx 判定 → Task 2（`ZipSupport`、`XlsxReader.looksLikeXlsx`）、Task 3（`BillImportParser.parse`、`extractBillFromZip`）、Task 6（`readBillBytes` 20 MiB 上限与提示）。
   - §4.2 平台识别与失败文案 → Task 3（`isHeader`、`UNRECOGNIZED_MESSAGE`、`NO_BILL_IN_ZIP_MESSAGE`）+ `BillImportParserTest`。
   - §4.3 微信 xlsx 读取（sharedStrings 富文本 / inlineStr / 稀疏列 / 序列日期 / 表头前范围） → Task 2 `XlsxReader` + `ExcelDate`，Task 3 `WechatBillParser`。
   - §4.4 CSV 解码/状态机/表头/时间/范围 → Task 2 `CsvReader`，Task 3 `AlipayBillParser` + `extractFileRange`。
   - §5 过滤优先级、金额解析、importRef、去重 → Task 3 `parseAmountCents`、Task 4 `BillImportPlanner.plan` + `BillImportPlannerTest.plan_skipsByPriorityOrder`。
   - §6 导入范围枚举、本月过滤、默认预选、切换不重解析 → Task 2 `ImportScope`、Task 4 `defaultScope/plan`、Task 6 `BillImportSheet` + `previewBillImport`。
   - §7 关键词表 / 支付宝分类映射 / 平台类型规则 / 收入规则 / 槽位回退链 → Task 4 `CategoryClassifier`、Task 5 `CategoryResolver` + 对应测试。
   - §8 目标账户创建/恢复、字段映射、备注拼接与 80 字截断、单事务写入、`ImportOutcome` → Task 5 `BillImportRepository.commit`、Task 4 `buildNote`。
   - §9 importRef 字段与索引、MIGRATION_1_2、DAO 两个查询、备份兼容 → Task 1 + `BillImportBackupCompatTest`；备份往返验证在 Task 7 Step 4。
   - §10 入口行、预览弹窗各区块与按钮文案、提交中禁用与进度、成功/失败 Toast → Task 6。
   - §11 代码结构与文件清单 → 文件结构总览 + 各任务 Files 一一对应（额外拆出 `ZipSupport.kt` 供 xlsx 与 zip 解包共用）。
   - §12.1 七个测试类 + `CategoryResolverTest` → Task 1–5；§12.2 基线数字 → Task 7 Step 3；§12.3 构建/迁移/真实账单/备份/release → Task 7。
2. **占位符扫描**：无 TBD / TODO / “类似 Task N” / 空泛步骤；所有测试与实现均为完整代码，所有运行命令给出具体 gradle/adb 命令与预期结果。
3. **类型一致性核对**：
   - `CsvReader.decodeText/parseCsv`、`XlsxReader.looksLikeXlsx/readRows`、`ExcelDate.parse/parseText` 在 Task 3 解析器中的调用名与 Task 2 定义一致。
   - `BillImportParser.parse(bytes): ParseResult`、`parseAmountCents`、`extractFileRange` 被 Task 3 两个 parser 与 Task 5 repository 以相同签名调用。
   - `CategoryClassifier.classify(platform, record)` 被 Task 4 planner 调用；`CategoryResolver.resolve(activeCategories)` 在 Task 5 preview/commit 与测试中签名一致；`ResolvedCategory.needCreate` 在 commit 中用于重建内置「其他」。
   - `BillImportSession`、`BillImportPrepareResult.Ready(session, defaultScope, preview)`、`ImportOutcome(platform, accountName, insertedCount, duplicateCount)` 在 Task 2 定义，Task 5 产出，Task 6 UI 以相同字段名消费。
   - `DefaultData.otherCategory(type, sortOrder, now)` 在 Task 1 定义与测试、Task 5 commit 调用一致；`BillPlatform` 的 `displayName/accountKey/refPrefix/defaultEmoji` 与 Task 3 解析器、Task 5 仓储引用一致。
   - 界面文案与 Global Constraints 列表逐条比对一致（含跳过统计分隔符 ` · `、`跳过重复 M 笔` 前导中文逗号）。


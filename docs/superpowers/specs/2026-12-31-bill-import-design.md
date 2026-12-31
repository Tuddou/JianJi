# 简记 · 微信/支付宝账单导入设计

- 日期：2026-12-31
- 状态：已评审通过（2026-12-31）
- 适用工程：`D:\workSpace\Project\JianJi`（原生 Android / Kotlin / Jetpack Compose / Room）

## 1. 背景与目标

用户日常用微信支付和支付宝，两个平台都支持导出账单文件（可选「当月」或「最近三月」）：

- 微信支付：`.xlsx`（官方下载为 zip 包内的 xlsx，也兼容列结构相同的 csv）
- 支付宝：`.csv`（GB18030 编码，导出信息与表头在文件前部）

目标是让用户在 App 内选择导出的账单文件，自动完成**解析 → 过滤 → 分类 → 去重 → 预览确认 → 批量写入**，无需手工逐笔录入；重复导入同一份或时间范围重叠的账单不会产生重复数据。

## 2. 范围

**本次要做**

- 「我的」页新增「导入微信/支付宝账单」入口，SAF 选文件（`.xlsx` / `.csv` / `.zip`）。
- 本地解析微信、支付宝账单，自动识别平台。
- 导入范围二选一：「本月账单」/「最近三月账单」，按文件头自动预选。
- 自动跳过不计收支、关闭/退款/失败、零金额、重复记录。
- 关键词 + 支付宝交易分类自动归类到现有分类。
- 导入预览（笔数/金额/分类分布/跳过统计/目标账户）与确认写入。
- 账单表新增 `importRef` 字段用于去重，Room 数据库版本 1 → 2 迁移；备份兼容。

**本次不做**

- 按支付方式（零钱、储蓄卡、花呗等）拆分多个账户。
- 中性交易（零钱提现/充值、花呗还款等）转转账导入。
- 导入撤销 / 回滚。
- 联网自动拉取账单（App 保持纯本地、不联网）。
- 修改现有默认分类体系、预算或统计口径。

## 3. 已确认的决策

| 问题 | 结论 |
| --- | --- |
| 账户归属 | 平台默认账户：微信账单记到「微信」账户，支付宝记到「支付宝」账户 |
| 不计收支 / 关闭退款 | 自动跳过，不导入 |
| 分类方式 | 关键词自动归类到现有分类，认不出归「其他」，导入后可手动改 |
| 导出范围 | 导入时提供「本月账单 / 最近三月账单」选择，过滤对应时间范围的记录 |

## 4. 输入文件与平台识别

### 4.1 文件形态与加载

- 选文件：`ActivityResultContracts.OpenDocument()`，MIME 传 `arrayOf("*/*")`（与现有恢复备份一致，避免不同文件管理器对 xlsx/zip/csv 的 MIME 判定不一致）。
- 读取为字节数组（IO 线程），大小上限 20 MiB，超出提示「文件过大，无法导入」。
- 若字节以 `PK\x03\x04` 开头且不是 xlsx（即 zip 压缩包）：遍历 zip 条目，跳过目录、`__MACOSX/` 与以 `.` 开头的隐藏文件，取第一个 `.xlsx` 或 `.csv` 条目继续解析；单个条目解压上限同为 20 MiB；找不到候选文件报错「压缩包里没有找到账单文件（xlsx / csv）」。
- xlsx 判断：zip 内包含 `xl/workbook.xml`（或 `xl/worksheets/` 下的工作表）。否则按文本账单（csv）处理。

### 4.2 平台识别（按表头列名，不依赖文件名）

读取到「表头行」后，按列名集合判断：

- 含 `交易单号` → **微信**（必需列：交易时间、交易类型、交易对方、商品、收/支、金额(元)、当前状态、交易单号）
- 含 `交易订单号`（或含 `交易分类`）→ **支付宝**（必需列：交易时间、交易分类、交易对方、商品说明、收/支、金额、交易状态、交易订单号）
- 都不满足 → 失败提示「无法识别该文件：请选择微信支付或支付宝导出的原始账单文件（xlsx / csv / zip）」。

微信导出的 csv 与 xlsx 列结构一致时走同一套字段映射（微信 csv 用列名 `交易时间`…）；若未来微信 csv 出现缺少必需列，同样按「无法识别」处理。

### 4.3 微信 xlsx 读取（自研最小读取器，不引第三方库）

- 解包后读取 `xl/sharedStrings.xml`（可缺省）与第一张工作表（优先 `xl/worksheets/sheet1.xml`，否则取名称匹配 `xl/worksheets/sheet\d+\.xml` 的第一个条目）。
- XML 解析用 `javax.xml.parsers.DocumentBuilderFactory`（JVM 单测与 Android 均可用），关闭外部实体 / DOCTYPE 防 XXE。
- 共享字符串：`<si>` 下拼接全部 `<t>` 文本（兼容富文本 `<r><t>`）。
- 单元格取值：`t="s"` 取共享字符串下标；`t="inlineStr"` 取 `<is>` 内文本；其余取 `<v>` 文本。按单元格 `r` 属性（如 `C7`）的列字母定位列，缺失单元格补空串，保证稀疏行不错位。
- 定位表头行：第一行「第一个非空单元格 == 交易时间」且包含 `交易单号` 的行；其下所有非空行为数据行。若干数据行单元格数不足时，缺列按空串处理。
- 日期：微信导出的交易时间是 Excel 序列值（如 `46386.99818287037`）；以 `1899-12-30T00:00` 为基准加 `round(serial * 86400)` 秒得到本地时间。若单元格本身是 `yyyy-MM-dd HH:mm:ss` 文本则直接按文本解析。
- 文件头范围：在表头行之前的文本行中正则匹配 `起始时间：\[([^]]+)]` 与 `终止时间：\[([^]]+)]`，解析为 `LocalDateTime`（解析失败则该字段为 null，不影响导入）。

支付宝表头前的说明行（`起始时间：[...] 终止时间：[...]`）同样用上述正则提取范围。

### 4.4 支付宝 / 文本账单 CSV 读取

- 解码：有 UTF-8 BOM → UTF-8；否则先严格 UTF-8 解码（`CharsetDecoder` 遇非法字节报错），失败回退 `GB18030`。
- CSV 解析：引号感知状态机（支持字段内逗号、换行、`""` 转义），输出行列表；每个字段做 `trim()`（支付宝交易订单号、商家订单号尾部带 `\t`）。
- 定位表头行：第一个「第一个非空单元格 == 交易时间」且包含 `收/支` 的行（支付宝在第 24 行附近，前面是导出信息和提示语）。
- 时间：`yyyy-MM-dd HH:mm:ss` 按设备本地时区转 `occurredAt` 毫秒（与 App 现有日期计算一致）。无法解析时间的行记为无效记录。
- 范围：在表头行之前的行中正则匹配 `起始时间：\[([^]]+)]`、`终止时间：\[([^]]+)]`。

## 5. 记录过滤与去重规则

解析阶段先把每行转成统一记录 `BillRecord`，再按以下**优先级从高到低**判定，命中即归入对应跳过原因：

| 顺序 | 规则 | 跳过原因（预览文案） |
| --- | --- | --- |
| 1 | 时间解析失败、行结构损坏 | 无效记录 |
| 2 | `收/支` 既不是 `支出` 也不是 `收入`（微信 `/`、支付宝 `不计收支`） | 不计收支 |
| 3 | 状态包含 `交易关闭` / `已全额退款` / `对方已退还` / `还款失败` / `交易失败` / `已取消` | 关闭或已退款 |
| 4 | 金额无法解析或 `<= 0`（如支付宝医保 0.00 元） | 零金额 |
| 5 | 交易单号（微信 `交易单号` / 支付宝 `交易订单号`）为空 | 无效记录 |
| 6 | 不在所选导入范围内（见第 6 节） | 非本月 |
| 7 | `importRef` 已存在于数据库（含已软删除的账单），或同一文件内重复出现 | 已导入过（重复） |

- 金额解析：去空白、`¥`、`￥`、`,` 后复用 `Money.parseDecimalToCents(allowNegative = false)` 转分。
- `importRef` 格式：`wechat:<交易单号>` / `alipay:<交易订单号>`。
- 中性交易说明：微信 `/` 记录正是零钱提现/充值；支付宝 `不计收支` 包含花呗还款、提现、退款成功记录、已关闭交易，统一跳过。
- 微信退款类收入（状态 `已全额退款`、`对方已退还`）跳过；对应的原支出行状态同样为 `已全额退款` 也被跳过，两边一致不产生单边账。

## 6. 导入范围

```kotlin
enum class ImportScope { CURRENT_MONTH, LAST_THREE_MONTHS }
```

- **本月账单（CURRENT_MONTH）**：只保留 `occurredAt` 落在当前自然月（按设备本地时区的 `YearMonth.now()`）内的记录；其余有效记录计入「非本月」跳过。
- **最近三月账单（LAST_THREE_MONTHS）**：保留文件内全部有效记录（平台导出的「最近三月」文件本身已限定范围）。
- **默认预选**：文件范围起始时间的年月 == 当前年月 → 预选 `CURRENT_MONTH`；否则（或读不到起始时间）→ 预选 `LAST_THREE_MONTHS`。
- 预览弹窗展示文件范围（如 `2026-09-30 ~ 2026-12-31`，取文件头起始/终止时间的日期），用户可随时切换范围，切换只重算不重新解析。
- 去重第 7 条在范围过滤之后判断，因此「先导最近三月、再导本月」或「先导本月、再导最近三月」都不会重复，只导入尚未入库的部分。

## 7. 自动分类规则

分类结果是 `CategorySlot`（对应内置分类的稳定 ID），纯函数实现，规则命中顺序如下。

### 7.1 支出

1. **关键词规则**（按顺序匹配，文本 = `交易类型/交易分类 + 交易对方 + 商品/商品说明`，转小写后做子串包含，命中即返回）：

| 顺序 | 分类 | 关键词 |
| --- | --- | --- |
| 1 | 餐饮 🍜 | 食堂、餐饮、美团、饿了么、麻辣烫、饭团、生煎、炸串、汉堡、小火锅、鸭腿饭、螺蛳粉、米线、面馆、烤鸭、热卤、烤面筋、咖啡、luckin、库迪、蜜雪、奶茶、海鲜、冒烤鸭、谷粮湾、炖顿湘、塔斯汀、肯德基、美式、零食、饭 |
| 2 | 交通 🚌 | 燕达巴士、滴滴、12306、中铁网络、地铁、公交、停车、出行、巴士、顺风车、打车、高铁、火车、乘车 |
| 3 | 日用 🧻 | 超市、拼多多、日用、纸巾、抽纸、厕纸、维达、金源超市、永辉、罗森、赵一鸣、便利店、小店、百货、京东七鲜、洗衣、热水、充值 |
| 4 | 医疗 💊 | 医院、药房、药店、医疗、诊所、卫健 |
| 5 | 娱乐 🎮 | 小黑盒、电影、游戏、娱乐、ktv、网吧 |
| 6 | 学习 📚 | 图文、打印、书店、文具、学费、课程 |
| 7 | 购物 🛍️ | 淘宝、京东、抖音、唯品会、匹克、服饰、鞋 |

2. **支付宝自带交易分类直映射**（关键词未命中时）：餐饮美食→餐饮、日用百货→日用、交通出行→交通、医疗健康→医疗、服饰装扮→购物、数码电器→购物、文化休闲→娱乐、教育培训→学习。
3. **平台交易类型规则**：微信 `交易类型` ∈ {转账, 群收款, 扫二维码付款, 微信红包} → 人情 🎁；支付宝 `交易分类` == 商业服务 → 人情 🎁（个人收钱码）。
4. **兜底**：其他 📦。

说明：关键词优先于支付宝分类，用于纠正平台错分的类目（例如支付宝把「库迪咖啡」标为医疗健康、把「好想来零食乐园」标为教育培训，会先被关键词归到餐饮）。

### 7.2 收入

1. 文本包含 `红包` → 红包 🧧；微信 `交易类型` == `微信红包` → 红包 🧧。
2. 包含 `工资` / `薪资` → 工资；`奖金` → 奖金；`兼职` → 兼职；`理财` / `收益` / `利息` → 理财。
3. 兜底：其他 ✨（个人转账收入、二维码收款、签到提现等）。

### 7.3 分类 ID 解析与回退（写入时）

`CategorySlot` 绑定内置分类稳定 ID（`Ids.stable("cat.expense.food")` 等，与 `DefaultData` 一致）：

- 命中分类存在且未删除、未归档、类型匹配 → 直接用；
- 否则回退到同类型「其他」分类（`cat.expense.other` / `cat.income.other`）；
- 「其他」也不可用 → 该类型 `sortOrder` 最小的可用分类；
- 该类型没有任何可用分类 → 用稳定 ID 重建内置「其他」分类（分类名「其他」，支出 📦 / 收入 ✨，颜色 `#8D8D8D`，`isBuiltIn = true`，`sortOrder = max + 1`）。

预览阶段的分类分布与写入阶段使用同一套解析逻辑（预览用当前分类快照计算）。

## 8. 账户与写入

### 8.1 目标账户

- 微信 → `Ids.stable("account.wechat")`（微信 💚）；支付宝 → `Ids.stable("account.alipay")`（支付宝 💙）。
- 写入事务内按 ID 查询账户（不过滤软删除）：
  - 存在且未删除：若 `archived == true` 则恢复为启用（`archived = false`）；
  - 不存在或已软删除：以稳定 ID 重建账户（保留原有初始余额/排序/创建时间，若原本不存在则初始余额 0、`sortOrder = max + 1`、`archived = false`）。
- 账户余额 = 初始余额 + 导入收入 − 导入支出，即平台流水净额；不代表真实钱包余额（实际资金多在银行卡/零钱/花呗），用户可在账户管理里自行设置初始余额。

### 8.2 账单字段映射

| TransactionEntity 字段 | 值 |
| --- | --- |
| `id` | `Ids.newId()`（UUID） |
| `type` | `TxType.EXPENSE` / `TxType.INCOME` |
| `amountCents` | 解析后金额（分） |
| `categoryId` | 第 7 节解析出的分类 ID |
| `accountId` | 第 8.1 节平台账户 ID |
| `toAccountId` | `null`（不导入转账类型） |
| `note` | 拼接 `交易对方 · 商品/商品说明`（微信取「交易对方」「商品」，支付宝取「交易对方」「商品说明」）；两段中为空或 `/` 的忽略；超过 80 字符截断为前 79 字符 + `…` |
| `occurredAt` | 交易时间（本地时区毫秒） |
| `createdAt` / `updatedAt` | 导入时刻 `System.currentTimeMillis()` |
| `deleted` | `false` |
| `importRef` | `wechat:<交易单号>` / `alipay:<交易订单号>` |

### 8.3 写入事务

确认导入时在一个 `database.withTransaction` 内完成：

1. 重新读取库内已有 `importRef` 集合（防止预览后状态变化）与当前可用分类、账户；
2. 解析目标账户（必要时创建/恢复）；
3. 分类 ID 解析与回退（必要时重建「其他」分类）；
4. 对计划项再次按 `importRef` 去重后 `insertAll` 批量写入（`OnConflictStrategy.REPLACE`，UUID 主键不会冲突）；
5. 返回 `ImportOutcome(insertedCount, duplicateCount, platform, accountName)`。

写入后首页、账单、统计、账户页均通过 Room Flow 自动刷新，无需额外通知。

## 9. 数据模型、迁移与备份兼容

### 9.1 表结构变更

`TransactionEntity` 末尾新增可空字段（默认 `null`）：

```kotlin
val importRef: String? = null
```

`@Entity(indices = [..., Index("importRef")])` 新增普通索引。

### 9.2 Room 迁移

`AppDatabase` 版本 `1 → 2`，新增并注册 `MIGRATION_1_2`：

```sql
ALTER TABLE transactions ADD COLUMN importRef TEXT
CREATE INDEX IF NOT EXISTS index_transactions_importRef ON transactions(importRef)
```

`Room.databaseBuilder(...).addMigrations(MIGRATION_1_2)`。不破坏现有数据。

### 9.3 DAO 新增

- `TransactionDao`：
  - `@Query("SELECT importRef FROM transactions WHERE importRef IS NOT NULL") suspend fun getAllImportRefs(): List<String>`（不过滤 `deleted`，用户删掉的导入账单也不允许再次导入）
- `AccountDao`：
  - `@Query("SELECT * FROM accounts WHERE id = :id") suspend fun getAnyById(id: String): AccountEntity?`

分类快照复用 `CategoryDao.getActiveForBackup()`（未删除，含归档），在内存中过滤 `!archived` 与类型。

### 9.4 备份兼容

- `BackupFile.schemaVersion` 保持 `1`，`BackupValidator` 不改。
- `importRef` 带默认值 `null`：旧备份 JSON 缺该字段时反序列化为 `null`；新备份由 `encodeDefaults = true` 写出该字段，恢复时保留去重信息；旧版本 App 读取新备份因 `ignoreUnknownKeys = true` 也不会报错。

## 10. 交互与界面

### 10.1 入口

「我的」→「数据」分区，在「导出备份」上方新增一行：

- 标题：导入微信/支付宝账单
- 副标题：选择微信 xlsx 或支付宝 csv 账单，自动分类去重
- 图标：`Icons.Rounded.ReceiptLong`
- 点击 → 调起系统文件选择器 → 读取字节 → 解析 → 弹出导入预览。

### 10.2 导入预览底部弹窗（`ModalBottomSheet`，样式与 `AccountPickerSheet` 一致）

从上到下：

1. 标题：`{微信|支付宝}账单导入`，副标题 `文件范围 {yyyy-MM-dd} ~ {yyyy-MM-dd}`（范围缺失时不显示）。
2. 导入范围选择：`PillTabs` 两项「本月账单」「最近三月账单」，默认按第 6 节预选；切换即时重算预览。
3. 汇总：将导入 `N` 笔；支出 `x` 笔 `¥…`、收入 `y` 笔 `¥…`（用 `jianJiColors.expense / income` 语义色，`tnum` 数字）。
4. 分类分布列表：emoji 徽标 + 分类名 + 笔数 + 金额（按金额降序，仅列有数据的分类）。
5. 跳过统计：仅列非零项，例如「不计收支 7 笔 · 关闭或已退款 7 笔 · 非本月 97 笔 · 已导入过 2 笔」。
6. 目标账户：`将记入「微信」账户`；账户不存在时显示 `（将自动创建）`。
7. 底部按钮：`取消`；主按钮 `确认导入 N 笔`（`N == 0` 时禁用并显示 `没有可导入的新账单`）。

提交中按钮禁用并显示进度；成功后关闭弹窗并 Toast：`已导入 N 笔账单`（若有因重复被跳过的项追加 `，跳过重复 M 笔`）；失败保持弹窗并用 Toast 展示原因。

### 10.3 错误提示

- 解析失败 / 无法识别 / 压缩包无账单 / 文件过大 → Toast 展示具体文案，不弹预览。
- 读取文件失败（SAF 返回流打不开、空文件）→ `读取文件失败或文件为空`。

## 11. 代码结构

新增包 `com.zh.jianji.data.billimport`（解析与规则为纯 Kotlin/JVM，无 Android 依赖）：

| 文件 | 职责 |
| --- | --- |
| `BillModels.kt` | `BillPlatform`、`BillDirection`、`ImportScope`、`SkipReason`、`CategorySlot`、`BillRecord`、`ParsedBill`、`PlannedImport`、`ImportPlan`、`BillImportPreview` 等数据模型 |
| `XlsxReader.kt` | `readRows(bytes: ByteArray): List<List<String>>` 最小 xlsx 读取（zip 条目 + DOM 解析 sharedStrings / sheet） |
| `CsvReader.kt` | `decodeText(bytes): String`（UTF-8 BOM / 严格 UTF-8 / GB18030）与 `parseCsv(text): List<List<String>>` |
| `ExcelDate.kt` | Excel 序列值 → 本地 `Long` 毫秒（1899-12-30 基准） |
| `WechatBillParser.kt` | 表头定位与列映射、范围提取、`BillRecord` 生成 |
| `AlipayBillParser.kt` | 同上（支付宝列名） |
| `BillImportParser.kt` | 入口：判断 zip / xlsx / csv、解包、平台识别、分派 parser，返回 `ParseResult`（`Success(ParsedBill)` / `Failure(message)`） |
| `CategoryClassifier.kt` | 第 7 节规则表与 `classify(record): CategorySlot` |
| `BillImportPlanner.kt` | 纯函数：`plan(parsed, scope, existingRefs, now): ImportPlan`（过滤、范围、去重、备注拼接、汇总） |
| `BillImportRepository.kt` | 组装 `BillImportSession`（解析 + 查重 + 分类/账户快照）、生成预览、事务写入；同文件内 `CategoryResolver` 负责第 7.3 节槽位 → 分类 ID 解析与回退 |

修改的现有文件：

- `data/db/Entities.kt`：`TransactionEntity` 加 `importRef` 与索引。
- `data/db/AppDatabase.kt`：version 2 + `MIGRATION_1_2` + `addMigrations`。
- `data/db/Daos.kt`：`TransactionDao.getAllImportRefs()`、`AccountDao.getAnyById()`。
- `data/db/DefaultData.kt`：新增内置键常量 `DefaultData.Keys`（如 `cat.expense.food`、`account.wechat`、`account.alipay`），`categories()` / `accounts()` 内部改用这些常量，供 `CategorySlot` 与平台账户引用，避免字符串散落。
- `di/AppContainer.kt`：注册 `billImportRepository = BillImportRepository(database)`。
- `ui/profile/ProfileViewModel.kt`：构造注入 `BillImportRepository`，提供 `prepareBillImport`、`previewBillImport`、`commitBillImport`。
- `ui/profile/ProfileScreen.kt`：入口行、文件选择器、读取字节、预览弹窗状态与提交。
- 新增 `ui/profile/BillImportSheet.kt`：导入预览弹窗 Composable。

## 12. 测试与验收

### 12.1 JVM 单元测试（`app/src/test/kotlin/com/zh/jianji/data/billimport/`）

| 测试类 | 覆盖点 |
| --- | --- |
| `XlsxReaderTest` | 测试内用 `ZipOutputStream` 现造最小 xlsx：共享字符串（含富文本 `<r><t>`）、inlineStr、数字单元格、稀疏列（缺单元格）、表头前说明行；断言行数据 |
| `ExcelDateTest` | 序列值 `46386.99818287037` → `2026-12-30 23:57:23` 本地时间；`46295.460439814815` → `2026-09-30 11:03:02` |
| `CsvReaderTest` | 引号内逗号/换行/`""` 转义；UTF-8 BOM；GB18030 解码回退；字段 trim 与尾部制表符 |
| `BillImportParserTest` | 造微信 xlsx / 支付宝 GB18030 csv / 内含两者的 zip：平台识别、表头定位、范围提取、字段映射、csv/xlsx 同一微信账单解析一致 |
| `CategoryClassifierTest` | 各关键词分类（食堂→餐饮、燕达巴士→交通、拼多多→日用、以岭医院→医疗、库迪咖啡→餐饮、好想来零食→餐饮、转账→人情、二维码收款→人情）、支付宝分类直映射、收入规则（红包/转账）、兜底其他 |
| `BillImportPlannerTest` | 跳过优先级（无效/不计收支/关闭退款/零金额/空单号/非本月/重复）、文件内重复、`importRef` 格式、备注拼接（空与 `/` 忽略、80 字截断）、本月 vs 最近三月笔数金额、默认范围预选 |
| `BillImportBackupCompatTest` | 旧版备份 JSON（无 `importRef` 字段）反序列化为 `null`；带 `importRef` 往返一致 |
| `CategoryResolverTest` | 分类槽位回退链：命中内置、归档回退「其他」、无「其他」回退最小 sortOrder、无可用分类标记重建「其他」 |

### 12.2 真实账单验收基线（用户 2026-12-31 导出的两份文件）

文件：`微信支付账单流水文件(20260930-20261231)_20261231105229.xlsx`、`支付宝交易明细(20260930-20261231).csv`；当前月按 2026-12 计算。

| 平台 | 范围 | 将导入 | 支出 | 收入 | 范围外 | 同范围跳过 |
| --- | --- | --- | --- | --- | --- | --- |
| 微信 | 最近三月 | 152 笔 | 114 笔 ¥2,399.75 | 38 笔 ¥385.89 | 0 | 不计收支 7、关闭或已退款 7 |
| 微信 | 本月 | 55 笔 | 43 笔 ¥793.60 | 12 笔 ¥168.92 | 97 | 同上 |
| 支付宝 | 最近三月 | 192 笔 | 181 笔 ¥1,887.26 | 11 笔 ¥64.29 | 0 | 不计收支 9、关闭或已退款 4、零金额 3 |
| 支付宝 | 本月 | 63 笔 | 57 笔 ¥627.58 | 6 笔 ¥15.77 | 129 | 同上 |

分类分布基线（支出）：

- 微信 · 最近三月：人情 35/¥1,268.51、交通 24/¥277.80、日用 24/¥258.13、餐饮 20/¥362.65、医疗 4/¥138.68、购物 4/¥45.19、其他 2/¥38.60、娱乐 1/¥10.19；收入：其他 31/¥358.03、红包 7/¥27.86。
- 微信 · 本月（支出）：人情 11/¥278.98、餐饮 11/¥224.05、医疗 3/¥133.05、交通 7/¥70.00、日用 8/¥38.73、其他 2/¥38.60、娱乐 1/¥10.19；收入：其他 10/¥168.40、红包 2/¥0.52。
- 支付宝 · 最近三月（支出）：餐饮 135/¥1,373.12、日用 34/¥364.80、购物 2/¥93.40、其他 1/¥29.81、交通 6/¥16.21、人情 2/¥6.00、医疗 1/¥3.92；收入：红包 11/¥64.29。
- 支付宝 · 本月（支出）：餐饮 40/¥375.62、日用 16/¥222.15、其他 1/¥29.81；收入：红包 6/¥15.77。

合并校验：最近三月共 344 笔，支出 295 笔 ¥4,287.01、收入 49 笔 ¥450.18；本月共 118 笔，支出 100 笔 ¥1,421.18、收入 18 笔 ¥184.69。

### 12.3 构建与模拟器端到端验证

1. `./gradlew :app:testDebugUnitTest :app:assembleDebug` 全部通过。
2. 覆盖安装到已有旧版数据库（v1）的模拟器/真机，启动后旧账单、分类、账户、预算完整保留（验证 1→2 迁移）。
3. `adb push` 两份真实账单到 `/sdcard/Download/`，在 App 内依次验证：
   - 选微信 xlsx → 预览默认选中「最近三月账单」，数字与 12.2 基线一致；切到「本月账单」变 55 笔、非本月 97；
   - 先在「本月账单」下确认导入 55 笔 → 账单页出现 12 月记录，备注形如「美团 · …」；统计页 12 月支出为 ¥793.60、收入 ¥168.92（微信部分）；账户页「微信」余额为 -¥624.68（收入 ¥168.92 − 支出 ¥793.60）；
   - 重新选同一 xlsx 切到「最近三月账单」→ 预览「已导入过 55 笔」、将导入 97 笔 → 确认后微信账户共 152 笔流水；
   - 选支付宝 csv → 默认「最近三月账单」192 笔 → 确认导入；再次选择同一文件 → 预览将导入 0 笔、全部为重复，确认按钮禁用；
   - 导入后「我的 → 导出备份」导出再导入，`importRef` 保留，重新导入账单仍能判重。
4. `assembleRelease` 通过，更新 `dist/简记-v1.0.0.apk`。

## 13. 边界与取舍记录

- 解析完全在内存中完成，不保存原始文件；预览包含全部计划项（数百条量级），切换范围不重读文件。
- 时间按设备本地时区解析；账单本身为 UTC+08:00，在国内设备上无偏差。
- 微信「转入零钱/零钱通」等若出现在其他导出中且 `收/支` 为 `/`，会被归为不计收支跳过，符合已确认策略。
- 导入的分类和账户都是 App 现有实体，导入后可像手工账一样编辑、删除、改分类；手工修改不会影响 `importRef`，仍保持去重。
- 若用户删除某条导入账单后重新导入同一份文件，该记录因 `importRef` 仍存在而不会复活。

# 简记 · 桌面小部件设计

- 日期：2026-12-31
- 状态：待评审
- 适用工程：`D:\workSpace\Project\JianJi`（原生 Android / Kotlin / Jetpack Compose / Room）
- 目标设备：红米 K60，澎湃 OS 3（Android 16 / API 36 及以上），同时兼容 AOSP 模拟器 API 37

## 1. 背景与目标

「简记」目前只有应用内页面，用户查看本月支出或记一笔都需要先打开 App。本次为简记新增一个**原生 Android 桌面小部件**「简记·月度概览」，让用户在澎湃 OS 桌面上直接看到本月支出、本月收入与总预算进度，并一键进入首页记账。

目标：

- 一个可缩放的自适应小部件（默认 4×2，可缩到 2×2），宽版展示预算，窄版只保留关键数字与记账入口。
- 数据口径与首页概览完全一致：只统计未删除账单，转账不计入，预算只取当月总预算，金额格式复用 `Money.format`。
- 数据变化后立即刷新；系统周期刷新兜底跨月。
- 适配澎湃 OS 3：原生 AppWidget 入口、静态深色模式资源、圆角与安全区、预览图与中文名称描述。
- 保持第一版最小：不引入第三方依赖，不加自定义闹钟/开机广播/配置页。

## 2. 范围

**本次要做**

- 新增小部件 Provider 与信息配置：默认 4×2、支持水平和垂直缩放至 2×2。
- 宽版 / 窄版两套 RemoteViews 布局，按小部件宽度自动切换。
- 数据查询与纯计算快照：本月支出、本月收入、总预算（含进度与超支文案）。
- 刷新触发：小部件添加/系统周期刷新/尺寸变化/应用内数据变化（增删改账单、设置或删除预算、导入账单、恢复备份）。
- 点击跳转：卡片主体→统计页；预算区→预算页；「记一笔」→首页。
- 深色模式静态资源、无障碍描述、应用内预览布局与静态预览图。
- 版本号升级到 `1.1.0`（`versionCode 2`），产出 `dist/简记-v1.1.0.apk`。
- 单元测试、构建、模拟器验证与 K60 安装说明。

**本次不做**

- 小米小部件中心（Mi Widget SDK）接入与审核上架。
- 锁屏小部件、负一屏专属适配、桌面堆叠专属适配。
- 多个独立小部件（如单独的 2×2 快捷记账组件）。
- 小部件内文字输入或小部件内直接记账。
- 用户可配置的小部件配置页（选择展示哪个账户/分类、主题切换等）。
- 后台常驻服务、精确闹钟、开机广播。
- 秒级/分钟级实时时钟。

## 3. 已确认的决策

| 问题 | 结论 |
| --- | --- |
| 实现方案 | 原生 `AppWidgetProvider` + `RemoteViews` XML，不引入 Jetpack Glance，不接小米 Widget SDK |
| 组件形态 | 单个自适应卡片，默认 4×2，可缩放至 2×2 |
| 宽版内容 | 本月支出、本月收入、总预算进度/剩余/超支文案、「＋ 记一笔」 |
| 窄版内容 | 本月支出、本月收入、「＋ 记一笔」；不显示预算 |
| 视觉风格 | 简记墨绿渐变卡片 + 米白文字 + 暖橙按钮/强调色，浅色与深色各一套静态配色 |
| 记账入口 | 「记一笔」直接打开 App 首页（首页即数字键盘记账页） |
| 其他点击 | 预算区→预算页；卡片其余区域→统计页 |
| 预算文案 | 复用首页口径：未设置、预算剩余、已超支三种状态 |
| 跨月刷新 | 依赖 `updatePeriodMillis=1800000`（30 分钟）系统周期刷新兜底；不引入 AlarmManager |

## 4. 总体架构与数据流

```
Room（transactions / budgets）
        │  sumByType / getActiveByMonth
        ▼
WidgetRepository.loadMonth(month) ──► WidgetData（原始分）
                                          │ MonthWidgetSnapshot.from()
                                          ▼
                                 MonthWidgetSnapshot（文案/进度/状态）
                                          │ WidgetUpdater.render()
                                          ▼
MonthOverviewWidgetProvider ──► AppWidgetManager.updateAppWidget(id, RemoteViews)
        ▲                                         ▲
        │ APPWIDGET_UPDATE / optionsChanged      │ requestUpdate（conflated 队列，100ms 合并）
        │ （添加、30 分钟周期、缩放）              │
        └──────────── 数据仓储 onDataChanged 回调 ─┘
                     （记账/改预算/导入/恢复备份）

RemoteViews 点击 PendingIntent（携带目标页面 extra）
        ▼
MainActivity（singleTop，onCreate / onNewIntent 解析）
        ▼
AppNav 消费一次性目标 → home / stats / budget
```

设计原则：

- 纯逻辑与 Android 渲染分离：快照计算、布局档位判定、路由值归一化都是纯 Kotlin，可在 JVM 单测覆盖；`WidgetUpdater` 只负责查库、组装 RemoteViews 与写回。
- 小部件只读数据库，不新增表、不改 Room 版本，不引入新依赖。
- 数据仓储通过默认为空的 `onDataChanged` 回调通知变化，保持现有构造调用与单测兼容。

## 5. 组件与界面规格

### 5.1 Provider 与清单元数据

- Provider 类：`com.zh.jianji.widget.MonthOverviewWidgetProvider`。
- 清单注册：`android:exported="false"`，仅声明 `android.appwidget.action.APPWIDGET_UPDATE` 意图过滤器，`android:label="@string/widget_name"`，meta-data 指向 `@xml/widget_month_overview_info`。
- 字符串资源：
  - `widget_name` = `简记·月度概览`（符合「应用名称·小部件名称」）
  - `widget_description` = `查看本月支出、收入与预算进度，一键记一笔`（20 字，≤22 字）
- `res/xml/widget_month_overview_info.xml`：

| 属性 | 值 | 说明 |
| --- | --- | --- |
| `minWidth` / `minHeight` | `250dp` / `110dp` | 默认占 4×2 |
| `minResizeWidth` / `minResizeHeight` | `110dp` / `110dp` | 最小缩为 2×2 |
| `targetCellWidth` / `targetCellHeight` | `4` / `2` | Android 12+ 目标格数 |
| `maxResizeWidth` / `maxResizeHeight` | 不设置 | 跟随桌面网格上限，放大时仍用宽版布局拉伸 |
| `updatePeriodMillis` | `1800000` | 30 分钟系统周期刷新兜底 |
| `initialLayout` | `@layout/widget_month_wide` | 初始宽版布局 |
| `previewLayout` | `@layout/widget_month_preview` | Android 12+ 选择器实时预览（4×2 示例数据） |
| `previewImage` | `@drawable/widget_preview` | 静态 PNG 预览图（`drawable-nodpi/widget_preview.png`，640×320） |
| `description` | `@string/widget_description` | Android 12+ 选择器描述 |
| `resizeMode` | `horizontal|vertical` | 支持拖拽缩放 |
| `widgetCategory` | `home_screen` | 仅桌面 |

### 5.2 布局切换规则

- `WidgetLayoutMode { WIDE, COMPACT }`。
- `WidgetLayoutMode.forWidth(minWidthDp: Float?)`：`null`、`<= 0` 或 `>= 240` 为 `WIDE`，否则 `COMPACT`。240dp 阈值保证 4×2 典型宽度（约 300dp）走宽版、2×2（约 150dp）走窄版，同时避免 220–239dp 的尴尬宽度把宽版挤坏。
- 宽度来源：`AppWidgetManager.getAppWidgetOptions(id)` 的 `OPTION_APPWIDGET_MIN_WIDTH`（横屏桌面下取同一值即可）。
- `onUpdate` 与 `onAppWidgetOptionsChanged` 都会重新查询快照并按当前宽度选择布局；初始布局为宽版，绑定后由 `onUpdate` 立即校正。
- 宽版与窄版各自 `match_parent` 高度，使用权重/留白吸收不同桌面网格、有无搜索框、导航栏差异。

### 5.3 视觉规范

- 卡片背景 `drawable/widget_bg_card.xml`：`shape=rectangle`，`gradient angle=315`，`startColor=@color/widget_hero_start`，`endColor=@color/widget_hero_end`，四角 `24dp`（与首页概览卡一致）。
- 圆角与安全区：卡片自带 24dp 圆角；内容边距 16dp（左右）/ 14dp（上下），满足澎湃 1080p 约 14dp 安全区；系统桌面若再裁剪圆角也不会切到内容。
- 固定色值（`values/colors.xml`，小部件专属命名）：

| 资源 | 浅色 | 深色（`values-night/colors.xml`） | 用途 |
| --- | --- | --- | --- |
| `widget_hero_start` | `#3A8F7C` | `#2C7365` | 渐变起点 |
| `widget_hero_end` | `#1F6355` | `#143A31` | 渐变终点 |
| `widget_on_hero` | `#FFFFFF` | `#F0F8F4` | 主文字、金额、进度条 |
| `widget_on_hero_soft` | `#E6FFFFFF` | `#D9F0F8F4` | 次要文字（月份、收入标签、预算文案） |
| `widget_on_hero_muted` | `#B8FFFFFF` | `#B3F0F8F4` | 标签（本月支出等） |
| `widget_accent` | `#FFD08A` | `#FFD08A` | 强调色（超支文案、预览点缀） |
| `widget_accent_text` | `#143D34` | `#143D34` | 暖橙按钮上的深绿文字 |
| `widget_panel` | `#1FFFFFFF` | `#1FFFFFFF` | 收入面板半透明底 |
| `widget_tag` | `#24FFFFFF` | `#24FFFFFF` | 月份标签底 |
| `widget_track` | `#38FFFFFF` | `#3DF0F8F4` | 预算进度条轨道 |

- 其他 drawable：
  - `widget_bg_add_pill.xml`：暖橙 `widget_accent` 实心，圆角 `999dp`（胶囊）。
  - `widget_bg_panel.xml`：`widget_panel` 实心，圆角 `14dp`。
  - `widget_bg_tag.xml`：`widget_tag` 实心，圆角 `8dp`。
  - `widget_progress_bar.xml`：`layer-list`，`@android:id/background` 为 `widget_track` 圆角 3dp，`@android:id/progress` 为 `widget_on_hero` 圆角 3dp + `clip`。
- 字体：使用系统默认字体（`sans-serif` / `sans-serif-medium`，数字加 `fontFeatureSettings="tnum"`）。金额与预算文案使用 `sp` 并开启单行自动缩小（`autoSizeTextType="uniform"`），避免大字体下截断；标签使用 `sp` 且 `maxLines=1`。
- 自动缩小（autoSize）TextView 的实现约定（API 37 实测）：API 37 的 `TextView.autoSizeText()` 在 `onLayout` 中以上一次 `getMeasuredHeight()` 为可用高度选字号，`wrap_content` 时高度会被首次量出的默认字号行高锁死，导致运行时金额偏小甚至被裁切。因此所有 autoSize 的 TextView 一律：**固定 `layout_height`（`widget_expense` 40dp、`widget_income` 26dp、`widget_income_line` 18dp）+ 显式 `android:textSize` 取 autoSize 上限 + `gravity="start|center_vertical"`**，让每次布局都能按固定高度与实际宽度重新选最大合适字号。
- RemoteViews 布局白名单不含 `android.widget.Space`，弹性占位用 `0dp×1dp`、`weight=1` 的空 `LinearLayout` 代替。
- 所有颜色都写在 XML 资源或 drawable 中，**不在 Kotlin 里按深浅色计算或动态设置颜色**。

### 5.4 宽版布局（`layout/widget_month_wide.xml`）

根 `LinearLayout`（vertical，`@+id/widget_root`，`match_parent`×`match_parent`，`paddingStart/End=16dp`，`paddingTop/Bottom=14dp`，背景 `@drawable/widget_bg_card`）：

1. **头部行**（horizontal，gravity center_vertical）
   - `widget_brand`：`简记`，15sp，sans-serif-medium，`widget_on_hero`，单行。
   - `widget_month`：`12月`，11sp，`widget_on_hero_soft`，背景 `widget_bg_tag`，padding 6dp×2dp，marginStart 8dp，单行。
   - 占位（0dp×1dp 空 `LinearLayout`，weight=1，RemoteViews 不支持 `Space`）。
   - `widget_add_button`：文案 `@string/widget_add_label`「＋ 记一笔」，12sp，sans-serif-medium，`widget_accent_text`，背景 `widget_bg_add_pill`，padding 12dp×5dp，gravity center；`contentDescription="记一笔"`；可点击。
2. **主体行**（horizontal，marginTop 4dp，`layout_height=0dp`，`weight=1`，gravity center_vertical）
   - 左列（vertical，weight=1，marginEnd 8dp）
     - 标签 `本月支出`：11sp，`widget_on_hero_muted`，单行。
     - `widget_expense`：动态金额，固定高 40dp，autoSize 18sp–28sp（`textSize=28sp` 初值），粗体，`widget_on_hero`，`tnum`，单行，`gravity=start|center_vertical`，ellipsize=end。
   - 收入面板（vertical，宽 104dp，背景 `widget_bg_panel`，padding 10dp×7dp）
     - 标签 `本月收入`：10sp，`widget_on_hero_soft`，单行。
     - `widget_income`：动态金额，固定高 26dp，autoSize 12sp–16sp（`textSize=16sp` 初值），sans-serif-medium，`widget_on_hero`，`tnum`，单行，`gravity=start|center_vertical`，ellipsize=end。
3. **预算区**（vertical，`@+id/widget_budget_area`，marginTop 6dp，paddingTop/Bottom 2dp，可点击）
   - `widget_budget_text`：正常/未设置文案，11sp，`widget_on_hero_soft`，autoSize 9sp–11sp，单行。
   - `widget_budget_over_text`：超支文案，11sp，sans-serif-medium，`widget_accent`，autoSize 9sp–11sp，单行；默认 `gone`。
   - `widget_budget_progress`：`ProgressBar`，`style="?android:attr/progressBarStyleHorizontal"`，`match_parent`×`5dp`，`marginTop=5dp`，`max=100`，`progressDrawable=@drawable/widget_progress_bar`，初始 `progress=0`。

### 5.5 窄版布局（`layout/widget_month_compact.xml`）

根 `LinearLayout`（vertical，`@+id/widget_root`，`match_parent`×`match_parent`，padding 14dp，背景 `@drawable/widget_bg_card`）：

1. **头部行**：`widget_brand`（`简记`，13sp，sans-serif-medium，`widget_on_hero`）、`widget_month`（11sp，`widget_on_hero_soft`，marginStart 6dp）、占位（同宽版）、`widget_add_button`（文案 `@string/widget_add_label`，11sp，padding 10dp×4dp，其余样式同宽版）。
2. **弹性占位**（0dp×1dp 空 `LinearLayout`，`weight=1`）。
3. **主数字区**：`本月支出` 标签（11sp，`widget_on_hero_muted`）+ `widget_expense`（固定高 40dp，autoSize 16sp–28sp，`textSize=28sp` 初值，粗体，`widget_on_hero`，`tnum`，单行，`gravity=start|center_vertical`，ellipsize=end）。
4. **弹性占位**（0dp×1dp 空 `LinearLayout`，`weight=1`）。
5. **收入行**：`widget_income_line`（固定高 18dp，单行，autoSize 8sp–11sp，`textSize=11sp` 初值，`widget_on_hero_soft`，`tnum`，`gravity=start|center_vertical`，ellipsize=end），内容为「本月收入 ¥x」。

窄版不包含预算区、不展示进度条。

### 5.6 状态与文案

`MonthWidgetSnapshot.from(data)` 计算以下字段，宽窄版共用：

| 字段 | 说明 |
| --- | --- |
| `monthLabel` | `"${month.monthValue}月"`，例如 `12月` |
| `expenseText` | `Money.format(expenseCents)`，例如 `¥1,286.50` |
| `incomeText` | `Money.format(incomeCents)`，例如 `¥6,500.00` |
| `compactIncomeText` | `"本月收入 ${incomeText}"` |
| `budgetState` | `UNSET / ON_TRACK / OVER` |
| `budgetText` | 见下表 |
| `budgetProgress` | 0–100 整数 |

预算判定（与首页、`BudgetMath` 一致）：

- `totalBudgetCents == null || totalBudgetCents <= 0` → `UNSET`，`budgetProgress = 0`，`budgetText = "未设置本月预算 · 去设置 ›"`。
- `expenseCents <= totalBudgetCents` → `ON_TRACK`，`budgetProgress = round(BudgetMath.progress(budget, spent) * 100).coerceIn(0, 100)`，`budgetText = "预算剩余 ${Money.format(remaining)} / 总预算 ${Money.format(budget)}"`。首次达到预算（支出 == 预算）仍为 `ON_TRACK`，`budgetProgress = 100`。
- `expenseCents > totalBudgetCents` → `OVER`，`budgetProgress = 100`，`budgetText = "本月预算已超支 ${Money.format(spent - budget)}"`。

宽版渲染时的视图状态：

| 预算状态 | `widget_budget_text` | `widget_budget_over_text` | `widget_budget_progress` |
| --- | --- | --- | --- |
| `UNSET` | 显示「未设置本月预算 · 去设置 ›」 | `gone` | `gone` |
| `ON_TRACK` | 显示预算剩余文案 | `gone` | 显示，progress=`budgetProgress` |
| `OVER` | `gone` | 显示超支文案 | 显示，progress=100 |

无障碍：`widget_add_button` 固定 contentDescription「记一笔」；根视图动态 contentDescription 为「简记月度概览：本月支出 ¥x，本月收入 ¥y，预算状态文案。点按查看统计」；宽版预算区动态 contentDescription 为预算文案 +「点按查看预算」。

### 5.7 预览布局与预览图

- `layout/widget_month_preview.xml`：静态宽版示例，不依赖运行时数据；月份「12月」、支出「¥1,286.50」、收入「¥6,500.00」、预算「预算剩余 ¥1,713.50 / 总预算 ¥3,000.00」、进度 43，其余样式与宽版一致。
- `drawable-nodpi/widget_preview.png`：640×320 的 4×2 静态预览图，内容是同一套示例数据的实际渲染效果，供不支持 `previewLayout` 的桌面选择器使用。生成方式：模拟器安装应用并添加小部件后，用 `adb exec-out screencap -p` 截屏，按卡片区域裁剪并缩放到 640×320，再保存为资源文件。

## 6. 数据与刷新

### 6.1 数据查询

- `TransactionDao` 新增：

```kotlin
@Query("""
    SELECT COALESCE(SUM(amountCents), 0) FROM transactions
    WHERE deleted = 0 AND type = :type AND occurredAt >= :start AND occurredAt < :end
""")
suspend fun sumByType(type: TxType, start: Long, end: Long): Long
```

- `WidgetRepository(database: AppDatabase)`：
  - `suspend fun loadMonth(month: YearMonth, zoneId: ZoneId = ZoneId.systemDefault()): WidgetData`
  - 用 `DateUtils.monthRange(month, zoneId)` 计算起止毫秒；`sumByType(EXPENSE)`、`sumByType(INCOME)`；`budgetDao.getActiveByMonth(month.key())` 取 `scope == TOTAL` 的 `amountCents`，无则为 `null`。
- `WidgetData(month: YearMonth, expenseCents: Long, incomeCents: Long, totalBudgetCents: Long?)`。
- 转账（`TRANSFER`）不参与上述汇总，因此天然不计入收支。

### 6.2 刷新触发

1. **Provider 触发**（`MonthOverviewWidgetProvider`）：
   - `onUpdate`：添加小部件、系统 30 分钟周期刷新、应用更新后由系统触发。
   - `onAppWidgetOptionsChanged`：用户缩放或桌面布局变化。
   - 两者都通过 `goAsync()` + IO 协程执行 `WidgetUpdater.updateAll(appContext)`，`finally` 中 `pendingResult.finish()`；异常只记录日志（`Log.w`），不向系统抛出。
2. **应用内数据变化触发**：
   - 仓储构造新增 `private val onDataChanged: () -> Unit = {}`，在以下位置成功后调用：
     - `TransactionRepository.add / update / softDelete`（每次调用后）。
     - `BudgetRepository.setBudget`（成功保存后）与 `remove`（`copyFromPreviousMonth` 内部复用 `setBudget`，不单独再加通知）。
     - `BillImportRepository.commit`：事务结束且 `outcome.insertedCount > 0` 时调用一次。
     - `BackupRepository.importJson`：导入成功（返回 `ImportResult.Success`）后调用一次，即使导入数据为空也刷新。
   - 不触发通知：分类增删改、账户增删改/归档、仅预览账单导入、导出备份、初始化默认分类与账户（均不影响本月收支与总预算）。
   - `AppContainer` 创建仓储时传入 `{ WidgetUpdater.requestUpdate(appContext) }`。
3. **WidgetUpdater 队列**：
   - `requestUpdate(context)` 把 `applicationContext` 投递到 `Channel<Context>(CONFLATED)`；后台协程取出后 `delay(100)` 再执行 `updateAll`，连续多次变更（如批量保存预算）合并为少量重绘。
   - 单次 `updateAll` 内部异常捕获并记录日志，队列循环继续。
4. **updateAll 流程**：
   - 从 `JianJiApplication.container.widgetRepository` 读取当前 `YearMonth.now(zone)` 数据并生成快照；
   - `AppWidgetManager.getAppWidgetIds(ComponentName(app, MonthOverviewWidgetProvider::class.java))` 为空则直接返回（不查库）；
   - 对每个 id 读取 `OPTION_APPWIDGET_MIN_WIDTH` 判定宽/窄版，`render()` 生成 `RemoteViews` 并 `updateAppWidget(id, views)`。
5. **跨月**：无 AlarmManager；依靠 30 分钟系统周期刷新，最迟约 30 分钟内切换为新月份数据。应用存活时任何数据变更、或桌面重新请求刷新都会立即按当前月份更新。

### 6.3 渲染约定（HyperOS 静态适配）

`WidgetUpdater.render(context, widgetId, snapshot, mode)` 只执行以下与主题/配置无关的操作：

- `setTextViewText`：月份、支出、收入、预算文案、窄版收入行。
- `setProgressBar(R.id.widget_budget_progress, 100, snapshot.budgetProgress, false)`（宽版）。
- `setViewVisibility`：预算两种文案与进度条的显示/隐藏。
- `setOnClickPendingIntent`：根布局、`widget_add_button`、`widget_budget_area`。
- `setContentDescription`：根布局、预算区（按钮的描述在 XML 中）。
- 窄版布局不存在预算控件时，跳过预算相关操作与对应点击；不访问不存在的 id。

不在 `render()` 中：读取 `Configuration.uiMode`、调用 `context.getColor()` 设置颜色、切换布局资源 `layout-night`、根据日期/时间设置颜色。深浅色由系统桌面重建缓存 RemoteViews 时按 `values-night` 自动解析。

## 7. 点击跳转

### 7.1 点击区域与目标

| 布局 | 点击区域 | 目标 | 说明 |
| --- | --- | --- | --- |
| 宽版 | `widget_add_button` | 首页 `home` | 首页即数字键盘记账页 |
| 宽版 | `widget_budget_area` | 预算页 `budget` | 未设置预算时也可进入设置 |
| 宽版 | 根布局其余区域 | 统计页 `stats` | 查看本月统计明细 |
| 窄版 | `widget_add_button` | 首页 `home` | 同上 |
| 窄版 | 根布局其余区域 | 统计页 `stats` | 同上 |

### 7.2 PendingIntent

- `WidgetNavigation.intentFor(context, destination)`：显式 `Intent(context, MainActivity::class.java)`，写入 extra `com.zh.jianji.extra.WIDGET_DESTINATION = destination`，flags 为 `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP`。
- requestCode：`widgetId * 4 + targetIndex`，`targetIndex` 为 `HOME=0`、`STATS=1`、`BUDGET=2`，保证同一小部件的不同点击区、不同小部件的 PendingIntent 互不覆盖。
- flags：`PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE`。

### 7.3 路由解析与导航

- `WidgetNavigation`：
  - 常量：`EXTRA_DESTINATION`、`DEST_HOME="home"`、`DEST_STATS="stats"`、`DEST_BUDGET="budget"`。
  - `normalize(raw: String?): String?`：仅接受以上三个值，其余（含 null/空串/未知值）返回 `null`（纯函数，可单测）。
  - `destinationFrom(intent: Intent?): String? = normalize(intent?.getStringExtra(EXTRA_DESTINATION))`。
- `AndroidManifest.xml`：`MainActivity` 增加 `android:launchMode="singleTop"`。
- `MainActivity`：
  - 持有 `widgetRoute = MutableStateFlow<String?>(null)`。
  - `onCreate`：仅当 `savedInstanceState == null` 时用 `WidgetNavigation.destinationFrom(intent)` 初始化 `widgetRoute`（旋转/配置变更重建不重复跳转）。
  - `onNewIntent(intent)`：`super`、`setIntent(intent)`，再设置 `widgetRoute.value = WidgetNavigation.destinationFrom(intent)`。
  - `setContent` 中收集 `widgetRoute` 并传给 `AppNav(widgetDestination, onWidgetDestinationHandled = { widgetRoute.value = null })`。
- `AppNav` 新增参数 `widgetDestination: String? = null`、`onWidgetDestinationHandled: () -> Unit = {}`，在 `NavHost` 前用 `LaunchedEffect(widgetDestination)` 消费：
  - `home` / `stats`：先 `navController.popBackStack(startDestinationId, inclusive = false, saveState = false)` 不保存状态地弹掉起始页之上的二级页，再按底部 Tab 的 `navigateTopTab`（`popUpTo(startDestination) { saveState = true }`、`launchSingleTop = true`、`restoreState = true`）切换。原因（Navigation 2.10 multi-back-stack 实测）：若 App 停在二级页（如 `budget`）时被小部件直接唤到 `stats`，直接带 `saveState=true` 切换会把二级页记到起始页的 `backStackMap` 名下，之后用户点底部「首页」Tab 时 `restoreState=true` 会把这页预算页恢复出来。先 `saveState=false` 弹掉二级页可避免。
  - `budget`：`navController.navigate("budget") { launchSingleTop = true }`，保留当前页面在返回栈中。
  - 非法/空值：不导航。
  - 处理完（或值非法）后调用 `onWidgetDestinationHandled()` 置空，避免重组重复触发。
- 冷启动经小部件进入 `stats` 或 `budget` 时，导航从 `home` 起始后再跳到目标，按返回键回到首页；热启动经小部件进入 `stats`/`home` 时二级页被不保存地弹掉后落到目标 Tab，进入 `budget` 时在现有栈上叠加预算页。

## 8. 澎湃 OS 适配清单

| 项 | 做法 |
| --- | --- |
| 入口 | 原生 Android AppWidget；K60 上通过桌面双指捏合/长按 → 添加小部件 → 搜索「简记」或在「安卓小部件」中找到「简记·月度概览」 |
| 名称与描述 | 「简记·月度概览」+ 20 字描述，符合澎湃小部件命名/介绍规范 |
| 尺寸 | 默认 4×2，最小 2×2，支持自由缩放；两套布局按实际宽度切换，不依赖固定分辨率 |
| 圆角与安全区 | 卡片圆角 24dp，内容边距 ≥14dp，适配 1080p/2K、不同桌面网格与有无搜索框 |
| 深色模式 | `values/colors.xml` + `values-night/colors.xml` 静态颜色；不在 RemoteViews 代码中动态设色，兼容澎湃桌面缓存 RemoteViews 重建 |
| 预览 | `previewLayout`（Android 12+）+ `previewImage` 静态 PNG，兼容不同版本小部件选择器 |
| 刷新 | 数据变更即时刷新 + 系统 30 分钟周期刷新兜底；不依赖自启动/后台服务；若用户反馈跨月或后台刷新偏慢，可在系统设置中为简记打开自启动（可选，非必需） |
| 无障碍 | 标题/正文对比度按深绿底白字设计；金额与预算文案单行自动缩小；按钮、预算区、整卡提供 contentDescription 播报 |
| 兜底 | 原生 AppWidget 同时兼容 AOSP 与其他品牌桌面；不调用任何小米私有 API |

## 9. 代码改动清单

**新增**

| 文件 | 作用 |
| --- | --- |
| `app/src/main/kotlin/com/zh/jianji/widget/MonthWidgetSnapshot.kt` | `WidgetData`、`BudgetState`、`WidgetLayoutMode`、`MonthWidgetSnapshot` 纯计算 |
| `app/src/main/kotlin/com/zh/jianji/widget/WidgetRepository.kt` | 查询当月收支与总预算 |
| `app/src/main/kotlin/com/zh/jianji/widget/WidgetUpdater.kt` | 合并刷新队列、读取全部小部件、渲染并写回 RemoteViews |
| `app/src/main/kotlin/com/zh/jianji/widget/MonthOverviewWidgetProvider.kt` | `AppWidgetProvider`，处理 `onUpdate` / `onAppWidgetOptionsChanged` |
| `app/src/main/kotlin/com/zh/jianji/widget/WidgetNavigation.kt` | 目标常量、`normalize`、`destinationFrom`、`intentFor` |
| `app/src/main/res/xml/widget_month_overview_info.xml` | Provider 元数据 |
| `app/src/main/res/layout/widget_month_wide.xml` | 4×2 宽版布局 |
| `app/src/main/res/layout/widget_month_compact.xml` | 2×2 窄版布局 |
| `app/src/main/res/layout/widget_month_preview.xml` | 选择器静态预览布局 |
| `app/src/main/res/drawable/widget_bg_card.xml` | 墨绿渐变圆角卡片背景 |
| `app/src/main/res/drawable/widget_bg_add_pill.xml` | 暖橙胶囊按钮背景 |
| `app/src/main/res/drawable/widget_bg_panel.xml` | 收入面板背景 |
| `app/src/main/res/drawable/widget_bg_tag.xml` | 月份标签背景 |
| `app/src/main/res/drawable/widget_progress_bar.xml` | 预算进度条 drawable |
| `app/src/main/res/drawable-nodpi/widget_preview.png` | 4×2 静态预览图（640×320） |
| `app/src/main/res/values-night/colors.xml` | 深色模式小部件配色 |
| `app/src/test/kotlin/com/zh/jianji/widget/MonthWidgetSnapshotTest.kt` | 快照与布局档位单测 |
| `app/src/test/kotlin/com/zh/jianji/widget/WidgetNavigationTest.kt` | 路由归一化单测 |
| `docs/superpowers/specs/2026-12-31-desktop-widget-design.md` | 本设计文档 |
| `docs/superpowers/plans/2026-12-31-desktop-widget.md` | 实施计划（评审后编写） |

**修改**

| 文件 | 改动 |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | `MainActivity` 加 `launchMode="singleTop"`；注册 `MonthOverviewWidgetProvider` receiver 与 meta-data |
| `app/src/main/res/values/colors.xml` | 新增 10 个小部件颜色（浅色） |
| `app/src/main/res/values/strings.xml` | 新增 `widget_name`、`widget_description`、`widget_brand`、`widget_add_label`、`widget_expense_label`、`widget_income_label` |
| `app/src/main/kotlin/com/zh/jianji/MainActivity.kt` | 解析小部件目标并传给 `AppNav`，支持 `onNewIntent` |
| `app/src/main/kotlin/com/zh/jianji/ui/AppNav.kt` | 接收 `widgetDestination` 并消费导航 |
| `app/src/main/kotlin/com/zh/jianji/di/AppContainer.kt` | 创建 `WidgetRepository`；向 4 个仓储传入 `onDataChanged` 回调 |
| `app/src/main/kotlin/com/zh/jianji/data/db/Daos.kt` | `TransactionDao.sumByType` |
| `app/src/main/kotlin/com/zh/jianji/data/repo/TransactionRepository.kt` | `onDataChanged` 回调 + 增删改后通知 |
| `app/src/main/kotlin/com/zh/jianji/data/repo/BudgetRepository.kt` | `onDataChanged` 回调 + 保存/删除后通知 |
| `app/src/main/kotlin/com/zh/jianji/data/repo/BackupRepository.kt` | `onDataChanged` 回调 + 导入成功后通知；`appVersion` 写 `1.1.0` |
| `app/src/main/kotlin/com/zh/jianji/data/billimport/BillImportRepository.kt` | `onDataChanged` 回调 + 有写入时通知 |
| `app/build.gradle.kts` | `versionCode 2`、`versionName "1.1.0"` |

不改数据库结构、不改现有页面视觉与业务逻辑；`AppNav` 的现有调用方（仅 `MainActivity`）通过默认参数保持兼容。

## 10. 边界与错误处理

- **首次使用/无数据**：数据库未写入账单时显示 `¥0.00` / `¥0.00` / 未设置预算；不显示占位加载态（本地查询毫秒级完成）。
- **预算被删除或金额非法**：总预算视为 `UNSET`；金额 ≤0 的预算不显示为已设置（预算仓储本身限制保存金额 >0）。
- **超长金额**：`autoSizeTextType="uniform"` + 单行 + 最小字号兜底，必要时省略号；金额来自键盘/导入上限，正常范围可完整显示。
- **时区/日期边界**：起止时间用 `DateUtils.monthRange(YearMonth.now())`（设备本地时区），与首页一致；月初由系统周期刷新校正。
- **数据库/渲染异常**：`WidgetUpdater` 捕获异常写 `Log.w`，Provider 始终 `finish()`，不导致广播 ANR 或应用崩溃；失败时保留上一次 RemoteViews。
- **无小部件实例**：`updateAll` 先查 id 列表，空则直接返回，不做无谓查库。
- **重复点击/快速点击**：`singleTop` + `launchSingleTop` 避免重复打开页面；跳转目标处理一次后立即清空。
- **旋转屏幕**：`savedInstanceState == null` 保护 + `widgetRoute` 处理即清空，不重复跳转。
- **未知 extra**：`normalize` 返回 `null`，按普通启动处理（留在首页）。

## 11. 测试与验收

### 11.1 单元测试（`testDebugUnitTest`，需全量通过）

- `MonthWidgetSnapshotTest`
  - 零数据且无预算（2026-12）：`monthLabel` 为 `12月`、支出与收入均为 `¥0.00`、`UNSET`、未设置文案、进度 0、窄版收入行为 `本月收入 ¥0.00`。
  - 预算内：支出 128650 / 收入 650000 / 预算 300000 → `ON_TRACK`、`预算剩余 ¥1,713.50 / 总预算 ¥3,000.00`、进度 43。
  - 刚好等于预算：`ON_TRACK`、剩余 `¥0.00`、进度 100。
  - 超支：支出 328650 / 预算 300000 → `OVER`、`本月预算已超支 ¥286.50`、进度 100。
  - 有预算但零支出：`ON_TRACK`、进度 0、剩余等于总预算。
  - 预算为 0 或负数：按 `UNSET` 处理。
  - 大额分组格式：999999999 分 → `¥9,999,999.99`。
  - 布局档位边界：`null`、`0f`、`-1f` → `WIDE`；`239.9f` → `COMPACT`；`240f`、`320f` → `WIDE`。
- `WidgetNavigationTest`
  - `normalize("home")`→`home`、`"stats"`→`stats`、`"budget"`→`budget`。
  - `null`、`""`、`"unknown"`、`"HOME"`（大小写敏感）→ `null`。
- 既有单测全部保持通过。

### 11.2 构建

- `gradlew.bat testDebugUnitTest assembleDebug assembleRelease` 通过。
- 产出 `app/build/outputs/apk/release/app-release.apk`，复制为 `dist/简记-v1.1.0.apk`。

### 11.3 模拟器验证（API 37，`Medium_Phone_API_37.0`）

在模拟器安装 Debug/Release 包后验证并保留截图到 `build/widget-check/`：

- 安装后桌面/启动器小部件列表能看到「简记·月度概览」并添加到桌面。
- 宽版显示：月份、本月支出、本月收入、预算状态、「＋ 记一笔」布局正常，不溢出、不重叠。
- 记账后（含撤销/删除）、设置/删除预算后、恢复备份/导入账单后，小部件数字与文案即时更新；口径与首页概览一致。
- 缩放到 2×2 左右时自动切换窄版；放大回 4×2 切回宽版。
- 点击「＋ 记一笔」进入首页；点击预算区进入预算页；点击卡片其余区域进入统计页；冷启动、已在后台、旋转屏幕三种情况均不重复跳转。
- 深色模式切换后小部件仍清晰可读（系统桌面重建 RemoteViews）。
- 调大系统字体后金额/标签不被截断到不可读。

若 AOSP 模拟器桌面无法通过自动化完成添加小部件的全部步骤，记录已完成项与未完成项，并以真机操作步骤兜底，不把未验证项写成已验证。

**验证记录（API 37 模拟器，1080×2400 / density 420，截图存 `build/widget-check/`）**

- 添加与显示：小部件选择器可见「简记·月度概览」并成功绑定桌面；宽版零数据/预算内/超支三态、窄版 2×2 均渲染正常。
- 自动缩小修复：修复前宽版支出运行时被压到约 18sp、收入约 14sp，窄版支出被裁切；改为固定高度 + 显式初值后，宽版 28sp/16sp、窄版 28sp/11sp 满字号显示，4×2↔2×2 往返缩放均正常。
- 点击与路由：＋记一笔→首页、预算区→预算页、卡片→统计页（冷启动 force-stop 后约 5 秒系统重建 PendingIntent 的窗口期除外）；预算页→小部件→统计页→点底部「首页」Tab 不再弹回预算页。
- 刷新：新增/修改支出、设总预算后立即刷新；超支后文案切暖橙并满进度条。
- 深色模式：`cmd uimode night yes/no` 切换后桌面按 `values-night` 重新解析，卡片渐变像素采样 `#2a6d60`（夜间）↔ `#378b78`（白天），无需等待数据刷新。
- 大字体：`font_scale 1.3` 下宽版/窄版金额自动缩小后仍单行完整显示，标签、超支文案与胶囊按钮无裁切；已恢复 `1.0`。
- 未验证：K60 真机（未连接）；横屏旋转（桌面通常锁定竖屏，未纳入本次验收）。

### 11.4 K60 真机

当前 `adb devices` 只有模拟器，K60 未连接。交付后提供步骤：

1. 安装：`adb install -r dist/简记-v1.1.0.apk`（或把 APK 传到手机安装）。
2. 添加：桌面双指捏合或长按空白处 → 添加小部件 → 搜索「简记」/进入「安卓小部件」→ 选择「简记·月度概览」拖到桌面。
3. 缩放：长按小部件拖动边缘在 4×2 与 2×2 间调整。
4. 验证：点击三处区域；记一笔后回到桌面看数字是否更新；切换系统深色模式查看外观。
5. 可选：若希望后台/跨月刷新更及时，在系统设置中允许简记自启动。

真机连上后可按用户授权代装与复验。

## 12. 版本与产物

- `app/build.gradle.kts`：`versionCode = 2`，`versionName = "1.1.0"`。
- `BackupRepository.exportJson()` 的 `appVersion` 同步为 `"1.1.0"`；备份 `schemaVersion` 与结构不变。
- 交付物：`dist/简记-v1.1.0.apk`（release 构建，沿用现有 debug 签名配置）。
- 不提交/覆盖 dist 中已有的 `简记-v1.0.0.apk`。

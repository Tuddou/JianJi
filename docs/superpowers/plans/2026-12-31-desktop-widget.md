# 简记 · 桌面小部件实施计划

- 日期：2026-12-31
- 依据：[设计文档](../specs/2026-12-31-desktop-widget-design.md)
- 版本：1.1.0（versionCode 2）

## 步骤

1. **静态资源**
   - `values/colors.xml` 增加 10 个小部件浅色颜色；新增 `values-night/colors.xml` 深色颜色。
   - `values/strings.xml` 增加 `widget_name`、`widget_description`、`widget_brand`、`widget_add_label`、`widget_expense_label`、`widget_income_label`、`widget_no_budget`。
   - 新增 drawable：`widget_bg_card`、`widget_bg_add_pill`、`widget_bg_panel`、`widget_bg_tag`、`widget_progress_bar`。
   - 新增布局：`widget_month_wide`、`widget_month_compact`、`widget_month_preview`。
   - 新增 `xml/widget_month_overview_info.xml` 与 `drawable-nodpi/widget_preview.png`。
2. **纯逻辑与路由**
   - 新增 `widget/MonthWidgetSnapshot.kt`：`WidgetData`、`BudgetState`、`WidgetLayoutMode`、`MonthWidgetSnapshot`。
   - 新增 `widget/WidgetNavigation.kt`：目标常量、`normalize`、`destinationFrom`、`intentFor`、`pendingIntent`。
   - 新增单测 `MonthWidgetSnapshotTest`、`WidgetNavigationTest`。
3. **数据与刷新**
   - `TransactionDao.sumByType` 一次性查询。
   - 新增 `widget/WidgetRepository.kt` 读取当月收支与总预算。
   - 新增 `widget/WidgetUpdater.kt`：100ms 合并队列、读取全部实例、按宽度选布局、渲染 RemoteViews。
   - 新增 `widget/MonthOverviewWidgetProvider.kt`：`onUpdate` / `onAppWidgetOptionsChanged` 经 `goAsync()` 刷新。
4. **数据变化通知**
   - `TransactionRepository`、`BudgetRepository`、`BackupRepository`、`BillImportRepository` 增加 `onDataChanged: () -> Unit = {}` 并在成功后调用（账单导入仅写入数 > 0）。
   - `AppContainer` 创建 `WidgetRepository` 并传入通知回调。
5. **点击跳转**
   - `AndroidManifest.xml`：`MainActivity` 加 `singleTop`，注册 widget receiver。
   - `MainActivity`：解析 `onCreate`（`savedInstanceState == null`）与 `onNewIntent` 的 widget 目标。
   - `AppNav`：新增 `widgetDestination` / `onWidgetDestinationHandled`，`LaunchedEffect` 消费导航。
6. **版本**
   - `app/build.gradle.kts`：`versionCode = 2`、`versionName = "1.1.0"`；`BackupRepository` 的 `appVersion = "1.1.0"`。
7. **验证**
   - `gradlew.bat testDebugUnitTest assembleDebug assembleRelease` 全量通过。
   - 模拟器安装：查看小部件列表、添加、宽/窄展示、点击跳转、记账/预算/备份变更后刷新、深色模式。
   - 截屏裁剪生成 `widget_preview.png` 并复跑构建。
   - 复制 release APK 为 `dist/简记-v1.1.0.apk`。
8. **提交**
   - 仅提交本次小部件相关文件；不触碰工作区中原有的未提交改动。

## 验收

- 全部单测通过，debug/release 构建成功。
- 模拟器验证项逐条记录结果；未能验证项如实说明。
- 交付 `dist/简记-v1.1.0.apk` 与 K60 安装/添加说明。

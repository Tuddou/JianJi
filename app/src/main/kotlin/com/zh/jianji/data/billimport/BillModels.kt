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

/** 记录被跳过的原因（预览统计文案）。 */
enum class SkipReason(val label: String) {
    INVALID("无效记录"),
    NEUTRAL("不计收支"),
    CLOSED_OR_REFUNDED("关闭或已退款"),
    ZERO_AMOUNT("零金额"),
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

/** 一份账单文件的解析结果（zip 内含多个账单文件时已合并为一份）。 */
data class ParsedBill(
    val platform: BillPlatform,
    val records: List<BillRecord>
)

/** 文件解析入口结果。 */
sealed interface ParseResult {
    data class Success(val bill: ParsedBill) : ParseResult
    data class Failure(val message: String) : ParseResult
}

/** 计划写入的一条账单（已过滤、归类，含备注与去重键）；转账记录 slot 为 null，direction 区分转出/转入。 */
data class PlannedImport(
    val type: TxType,
    val amountCents: Long,
    val occurredAt: Long,
    val direction: BillDirection,
    val slot: CategorySlot?,
    val note: String,
    val importRef: String
)

/** 纯函数生成的导入计划：计划项 + 收支/转账汇总 + 跳过统计。 */
data class ImportPlan(
    val totalRecords: Int,
    val items: List<PlannedImport>,
    val expenseCount: Int,
    val expenseCents: Long,
    val incomeCount: Int,
    val incomeCents: Long,
    val transferCount: Int,
    val transferCents: Long,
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

/** 导入预览（UI 直接渲染）；rangeStart / rangeEnd 为记录中最早与最晚的交易时间（无有效记录时为 null）。 */
data class BillImportPreview(
    val platform: BillPlatform,
    val rangeStart: Long?,
    val rangeEnd: Long?,
    val totalRecords: Int,
    val importCount: Int,
    val expenseCount: Int,
    val expenseCents: Long,
    val incomeCount: Int,
    val incomeCents: Long,
    val transferCount: Int,
    val transferCents: Long,
    val categoryRows: List<PreviewCategoryRow>,
    val skipped: List<SkippedStat>,
    val account: PreviewAccount,
    val contactAccount: PreviewAccount
)

/** 一次导入会话：保存解析结果与生成预览所需的快照（查重集合、分类、平台账户与转账对端「往来」账户）。 */
class BillImportSession internal constructor(
    val bill: ParsedBill,
    internal val existingRefs: Set<String>,
    internal val activeCategories: List<CategoryEntity>,
    internal val accountName: String,
    internal val accountEmoji: String,
    internal val accountWillCreate: Boolean,
    internal val contactAccountName: String,
    internal val contactAccountEmoji: String,
    internal val contactAccountWillCreate: Boolean
)

/** 准备导入的结果：就绪（含预览）或失败文案。 */
sealed interface BillImportPrepareResult {
    data class Ready(
        val session: BillImportSession,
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

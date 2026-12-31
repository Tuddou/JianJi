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

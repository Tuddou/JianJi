package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.TxType

/** 纯函数导入计划：过滤、去重、归类、备注拼接与汇总。 */
object BillImportPlanner {
    /** 命中任一关键字即判定为关闭 / 退款 / 失败的交易状态。 */
    private val badStatusKeywords = listOf("交易关闭", "已全额退款", "对方已退还", "还款失败", "交易失败", "已取消")

    /** 备注最大长度（字符数）。 */
    private const val MAX_NOTE_LENGTH = 80

    /**
     * 生成导入计划：文件内全部有效记录按各自交易时间入账，不做时间范围筛选；
     * existingRefs 为库内全部已有 importRef（含已软删除账单）。
     */
    fun plan(bill: ParsedBill, existingRefs: Set<String>): ImportPlan {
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
            val importRef = "${bill.platform.refPrefix}:${record.orderId}"
            if (importRef in existingRefs || !seenRefs.add(importRef)) {
                skip(SkipReason.DUPLICATE)
                continue
            }
            // 红包/转账按平台类型记为转账（slot 为空），其余记录按收支方向分类
            val isTransfer = CategoryClassifier.isTransfer(bill.platform, record.kind)
            val type = when {
                isTransfer -> TxType.TRANSFER
                record.direction == BillDirection.EXPENSE -> TxType.EXPENSE
                else -> TxType.INCOME
            }
            items.add(
                PlannedImport(
                    type = type,
                    amountCents = record.amountCents,
                    occurredAt = record.occurredAt,
                    direction = record.direction,
                    slot = if (isTransfer) null else CategoryClassifier.classify(bill.platform, record),
                    note = buildNote(record.party, record.goods),
                    importRef = importRef
                )
            )
        }
        val expenseItems = items.filter { it.type == TxType.EXPENSE }
        val incomeItems = items.filter { it.type == TxType.INCOME }
        val transferItems = items.filter { it.type == TxType.TRANSFER }
        return ImportPlan(
            totalRecords = bill.records.size,
            items = items,
            expenseCount = expenseItems.size,
            expenseCents = expenseItems.sumOf { it.amountCents },
            incomeCount = incomeItems.size,
            incomeCents = incomeItems.sumOf { it.amountCents },
            transferCount = transferItems.size,
            transferCents = transferItems.sumOf { it.amountCents },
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

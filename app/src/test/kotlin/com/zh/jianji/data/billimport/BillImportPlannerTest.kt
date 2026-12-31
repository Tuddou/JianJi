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

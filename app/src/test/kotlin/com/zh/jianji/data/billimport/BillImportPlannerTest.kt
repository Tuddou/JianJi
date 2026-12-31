package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** 导入计划纯函数测试：跳过优先级、去重、转账归类、备注与汇总（任意时间范围全部有效记录均入账）。 */
class BillImportPlannerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val dec15 = millis(2026, 12, 15, 12, 0, 0)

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
        records: List<BillRecord>
    ) = ParsedBill(platform, records)

    @Test
    fun plan_skipsByPriorityOrder() {
        val records = listOf(
            record(direction = BillDirection.INVALID, orderId = "bad-time"),           // 无效记录
            record(direction = BillDirection.NEUTRAL, orderId = "neutral"),            // 不计收支
            record(status = "已全额退款", orderId = "refunded"),                         // 关闭或已退款
            record(amountCents = 0L, orderId = "zero"),                                // 零金额
            record(occurredAt = 0L, direction = BillDirection.INVALID, orderId = ""),  // 无效时间优先于空单号
            record(orderId = ""),                                                      // 空单号 → 无效记录
            record(orderId = "existing")                                               // 已导入过
        )
        val plan = BillImportPlanner.plan(bill(records = records), setOf("wechat:existing"))
        assertEquals(0, plan.items.size)
        assertEquals(7, plan.totalRecords)
        assertEquals(3, plan.skipped[SkipReason.INVALID])
        assertEquals(1, plan.skipped[SkipReason.NEUTRAL])
        assertEquals(1, plan.skipped[SkipReason.CLOSED_OR_REFUNDED])
        assertEquals(1, plan.skipped[SkipReason.ZERO_AMOUNT])
        assertEquals(1, plan.skipped[SkipReason.DUPLICATE])
    }

    @Test
    fun plan_duplicateOrderIdsInSameFileAreSkipped() {
        val records = listOf(record(orderId = "dup"), record(orderId = "dup"), record(orderId = "dup2"))
        val plan = BillImportPlanner.plan(bill(records = records), emptySet())
        assertEquals(2, plan.items.size)
        assertEquals(1, plan.skipped[SkipReason.DUPLICATE])
        assertEquals(listOf("wechat:dup", "wechat:dup2"), plan.items.map { it.importRef })
    }

    @Test
    fun plan_buildsPlannedItemsWithTotalsAndNotes() {
        val records = listOf(
            record(direction = BillDirection.EXPENSE, amountCents = 1500L, orderId = "e1", party = "美团", goods = "谷粮湾鸭腿饭"),
            record(direction = BillDirection.INCOME, amountCents = 52L, kind = "二维码收款", party = "雨水河", goods = "/", orderId = "i1")
        )
        val plan = BillImportPlanner.plan(bill(records = records), emptySet())
        assertEquals(2, plan.items.size)
        val expense = plan.items[0]
        assertEquals(TxType.EXPENSE, expense.type)
        assertEquals(1500L, expense.amountCents)
        assertEquals(CategorySlot.FOOD, expense.slot)
        assertEquals(BillDirection.EXPENSE, expense.direction)
        assertEquals("美团 · 谷粮湾鸭腿饭", expense.note)
        assertEquals("wechat:e1", expense.importRef)
        val income = plan.items[1]
        assertEquals(TxType.INCOME, income.type)
        assertEquals(CategorySlot.OTHER_INCOME, income.slot)
        assertEquals(BillDirection.INCOME, income.direction)
        assertEquals("雨水河", income.note)
        assertEquals(1, plan.expenseCount)
        assertEquals(1500L, plan.expenseCents)
        assertEquals(1, plan.incomeCount)
        assertEquals(52L, plan.incomeCents)
        assertEquals(0, plan.transferCount)
        assertEquals(0L, plan.transferCents)
        assertTrue(plan.skipped.isEmpty())
    }

    @Test
    fun plan_classifiesWechatTransferAndRedpacketAsTransfer() {
        val records = listOf(
            record(direction = BillDirection.EXPENSE, amountCents = 20000L, kind = "转账", party = "李文彬 (L.)", goods = "转账备注:微信转账", status = "对方已收钱", orderId = "t1"),
            record(direction = BillDirection.INCOME, amountCents = 52L, kind = "微信红包", party = "李文彬", goods = "/", status = "已存入零钱", orderId = "t2"),
            record(direction = BillDirection.INCOME, amountCents = 1500L, kind = "转账", party = "伟", goods = "/", status = "已收钱", orderId = "t3")
        )
        val plan = BillImportPlanner.plan(bill(records = records), emptySet())
        assertEquals(3, plan.items.size)
        plan.items.forEach {
            assertEquals(TxType.TRANSFER, it.type)
            assertNull(it.slot)
        }
        assertEquals(3, plan.transferCount)
        assertEquals(21552L, plan.transferCents)
        assertEquals(0, plan.expenseCount)
        assertEquals(0L, plan.expenseCents)
        assertEquals(0, plan.incomeCount)
        assertEquals(0L, plan.incomeCents)
        // 方向保留：支出方向=发出，收入方向=收到
        assertEquals(BillDirection.EXPENSE, plan.items[0].direction)
        assertEquals(BillDirection.INCOME, plan.items[1].direction)
        assertEquals("李文彬 (L.) · 转账备注:微信转账", plan.items[0].note)
        assertEquals("李文彬", plan.items[1].note)
        assertEquals(BillDirection.INCOME, plan.items[2].direction)
    }

    @Test
    fun plan_classifiesAlipayTransferRedpacketAsTransfer() {
        val records = listOf(
            record(direction = BillDirection.INCOME, amountCents = 430L, kind = "转账红包", party = "伟", goods = "转账", orderId = "a1"),
            record(direction = BillDirection.INCOME, amountCents = 22L, kind = "转账红包", party = "支付宝", goods = "支付宝发红包你赚现金奖励", orderId = "a2"),
            record(direction = BillDirection.INCOME, amountCents = 2L, kind = "转账红包", party = "淘宝", goods = "淘宝签到提现", orderId = "a3")
        )
        val plan = BillImportPlanner.plan(bill(platform = BillPlatform.ALIPAY, records = records), emptySet())
        assertTrue(plan.items.all { it.type == TxType.TRANSFER && it.slot == null })
        assertEquals(3, plan.transferCount)
        assertEquals(454L, plan.transferCents)
        assertEquals("alipay:a1", plan.items[0].importRef)
        assertEquals(0, plan.incomeCount)
    }

    @Test
    fun plan_keepsRecordsOfAnyDateWithoutRangeFiltering() {
        // 任意时间范围账单：不做月份过滤，所有有效记录按各自交易时间入账
        val records = listOf(
            record(occurredAt = millis(2025, 1, 5, 9, 0, 0), orderId = "old-year"),
            record(occurredAt = millis(2026, 11, 15, 12, 0, 0), orderId = "nov"),
            record(occurredAt = dec15, orderId = "dec")
        )
        val plan = BillImportPlanner.plan(bill(records = records), emptySet())
        assertEquals(listOf("wechat:old-year", "wechat:nov", "wechat:dec"), plan.items.map { it.importRef })
        assertTrue(plan.skipped.isEmpty())
    }

    @Test
    fun plan_alipayUsesAlipayRefPrefix() {
        val records = listOf(record(orderId = "20261230001"))
        val plan = BillImportPlanner.plan(bill(platform = BillPlatform.ALIPAY, records = records), emptySet())
        assertEquals("alipay:20261230001", plan.items.single().importRef)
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

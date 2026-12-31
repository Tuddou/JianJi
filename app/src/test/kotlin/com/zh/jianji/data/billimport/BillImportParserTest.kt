package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/** 账单文件入口解析测试：xlsx、GB18030 csv、zip 包装（含多文件合并）与平台识别。 */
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
    fun parse_wechatXlsx_mapsFields() {
        val result = BillImportParser.parse(BillTestSupport.xlsxOf(wechatRows))
        assertTrue(result is ParseResult.Success)
        val bill = (result as ParseResult.Success).bill
        assertEquals(BillPlatform.WECHAT, bill.platform)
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
        assertEquals(2, fromCsvZip.bill.records.size)
    }

    @Test
    fun parse_zipWithMultipleBillFiles_mergesRecordsInOrder() {
        // 平台拆分的大账单（zip 内多个 xlsx）：按条目顺序合并全部记录
        val secondBill = listOf(
            listOf("微信支付账单明细"),
            listOf("起始时间：[2026-10-01 00:00:00] 终止时间：[2026-12-31 23:59:59]"),
            BillTestSupport.WECHAT_HEADER_ROW.split(","),
            BillTestSupport.wechatRow("46387.5", "转账", "李文彬 (L.)", "转账备注:微信转账", "支出", "¥20.00", "对方已收钱", "m200001")
        )
        val zip = BillTestSupport.zipOf(
            mapOf(
                "微信支付账单/微信支付账单(1).xlsx" to BillTestSupport.xlsxOf(wechatRows),
                "微信支付账单/微信支付账单(2).xlsx" to BillTestSupport.xlsxOf(secondBill)
            )
        )
        val result = BillImportParser.parse(zip)
        assertTrue(result is ParseResult.Success)
        val bill = (result as ParseResult.Success).bill
        assertEquals(BillPlatform.WECHAT, bill.platform)
        assertEquals(listOf("4200001", "m100001", "m200001"), bill.records.map { it.orderId })
        assertEquals("转账", bill.records[2].kind)
        assertEquals(2000L, bill.records[2].amountCents)
    }

    @Test
    fun parse_zipWithMixedPlatforms_returnsUnrecognized() {
        val alipayCsv = alipayRows.joinToString("\n") { it.joinToString(",") }
        val zip = BillTestSupport.zipOf(
            mapOf(
                "微信支付账单.xlsx" to BillTestSupport.xlsxOf(wechatRows),
                "支付宝交易明细.csv" to alipayCsv.toByteArray(Charset.forName("GB18030"))
            )
        )
        assertEquals(ParseResult.Failure(BillImportParser.UNRECOGNIZED_MESSAGE), BillImportParser.parse(zip))
    }

    @Test
    fun parse_zipWithUnrecognizedBillAmongFiles_returnsUnrecognized() {
        val zip = BillTestSupport.zipOf(
            mapOf(
                "微信支付账单.xlsx" to BillTestSupport.xlsxOf(wechatRows),
                "说明.csv" to "姓名,金额\n张三,10".toByteArray(Charsets.UTF_8)
            )
        )
        assertEquals(ParseResult.Failure(BillImportParser.UNRECOGNIZED_MESSAGE), BillImportParser.parse(zip))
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

    @Test
    fun parse_wechatHeaderMissingRequiredColumn_returnsUnrecognized() {
        // 命中微信表头但缺少必需列「金额(元)」时，按无法识别处理（spec §4.2）
        val text = listOf(
            "微信支付账单明细",
            "交易时间,交易类型,交易对方,商品,收/支,当前状态,交易单号",
            "2026-12-30 12:00:00,商户消费,美团,午餐,支出,支付成功,4200002"
        ).joinToString("\n")
        val result = BillImportParser.parse(text.toByteArray(Charsets.UTF_8))
        assertEquals(ParseResult.Failure(BillImportParser.UNRECOGNIZED_MESSAGE), result)
    }
}

package com.zh.jianji.data.billimport

/** 微信支付账单解析（xlsx 与列结构一致的 csv 共用）：表头定位、范围提取与字段映射。 */
object WechatBillParser {
    /** 是否为微信账单表头：第一个非空单元格是「交易时间」且包含「交易单号」。 */
    fun isHeader(row: List<String>): Boolean {
        val names = row.map { it.trim() }
        return names.firstOrNull { it.isNotEmpty() } == "交易时间" && names.contains("交易单号")
    }

    /** 解析微信账单行矩阵；找不到表头或缺少必需列时返回 null（按无法识别处理）。 */
    fun parse(rows: List<List<String>>): ParsedBill? {
        val headerIndex = rows.indexOfFirst { isHeader(it) }
        if (headerIndex < 0) return null
        val header = rows[headerIndex].map { it.trim() }
        val timeIdx = header.indexOf("交易时间")
        val kindIdx = header.indexOf("交易类型")
        val partyIdx = header.indexOf("交易对方")
        val goodsIdx = header.indexOf("商品")
        val dirIdx = header.indexOf("收/支")
        val amountIdx = header.indexOf("金额(元)")
        val statusIdx = header.indexOf("当前状态")
        val orderIdx = header.indexOf("交易单号")
        // 缺少任一必需列时不抛异常，交由调用方按「无法识别」处理（spec §4.2）
        if (listOf(timeIdx, kindIdx, partyIdx, goodsIdx, dirIdx, amountIdx, statusIdx, orderIdx).any { it < 0 }) {
            return null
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

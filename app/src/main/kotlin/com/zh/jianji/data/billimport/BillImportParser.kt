package com.zh.jianji.data.billimport

import com.zh.jianji.util.Money

/** 账单文件解析入口：自动判断 zip / xlsx / csv，按表头识别平台并分派到对应解析器。 */
object BillImportParser {
    /** 无法识别文件时的统一提示文案。 */
    const val UNRECOGNIZED_MESSAGE = "无法识别该文件：请选择微信支付或支付宝导出的原始账单文件（xlsx / csv / zip）"

    /** 压缩包内找不到账单文件时的提示文案。 */
    const val NO_BILL_IN_ZIP_MESSAGE = "压缩包里没有找到账单文件（xlsx / csv）"

    /** 解析金额文本为分：去掉空白与货币符号后交给 Money 校验，非法返回 null。 */
    internal fun parseAmountCents(raw: String): Long? {
        val cleaned = raw.trim().replace("¥", "").replace("￥", "").replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        return Money.parseDecimalToCents(cleaned, allowNegative = false)
    }

    /** 解析账单文件字节（xlsx / csv / 内含账单的 zip），返回成功结果或失败提示。 */
    fun parse(bytes: ByteArray): ParseResult {
        if (bytes.isEmpty()) return ParseResult.Failure("文件内容为空")
        return try {
            // 普通 zip 压缩包：先排除 xlsx（xlsx 本身也是 zip），再解出全部候选账单文件逐个解析后合并
            if (isZip(bytes) && !XlsxReader.looksLikeXlsx(bytes)) {
                val payloads = extractBillFilesFromZip(bytes) ?: return ParseResult.Failure(NO_BILL_IN_ZIP_MESSAGE)
                // 任一文件无法识别时整体报错，不静默丢弃记录
                val bills = payloads.map { parsePayload(it) ?: return ParseResult.Failure(UNRECOGNIZED_MESSAGE) }
                val merged = mergeBills(bills) ?: return ParseResult.Failure(UNRECOGNIZED_MESSAGE)
                ParseResult.Success(merged)
            } else {
                val bill = parsePayload(bytes) ?: return ParseResult.Failure(UNRECOGNIZED_MESSAGE)
                ParseResult.Success(bill)
            }
        } catch (e: Exception) {
            ParseResult.Failure("无法读取账单文件，请确认文件未损坏且为微信或支付宝导出的原始账单（xlsx / csv / zip）")
        }
    }

    /** 解析单个 xlsx 或 csv 账单文件字节；找不到表头或缺少必需列时返回 null（按无法识别处理）。 */
    private fun parsePayload(payload: ByteArray): ParsedBill? {
        val rows = if (isZip(payload)) {
            XlsxReader.readRows(payload)
        } else {
            CsvReader.parseCsv(CsvReader.decodeText(payload))
        }
        return parseRows(rows)
    }

    /** 合并 zip 内同一平台的多份账单：记录按文件顺序拼接；平台不一致返回 null。 */
    private fun mergeBills(bills: List<ParsedBill>): ParsedBill? {
        val platform = bills.first().platform
        // 同一压缩包内混入不同平台的账单时无法合并，按无法识别处理
        if (bills.any { it.platform != platform }) return null
        return ParsedBill(platform, bills.flatMap { it.records })
    }

    /** 从行矩阵中识别平台并解析；找不到表头或缺少必需列时返回 null（按无法识别处理）。 */
    internal fun parseRows(rows: List<List<String>>): ParsedBill? = when {
        rows.any { WechatBillParser.isHeader(it) } -> WechatBillParser.parse(rows)
        rows.any { AlipayBillParser.isHeader(it) } -> AlipayBillParser.parse(rows)
        else -> null
    }

    /** 按文件头魔数（PK\x03\x04）判断字节串是否为 zip 容器。 */
    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    /** 从压缩包里收集全部候选账单文件（.xlsx / .csv，跳过目录、隐藏文件与 __MACOSX）；没有候选返回 null。 */
    private fun extractBillFilesFromZip(bytes: ByteArray): List<ByteArray>? {
        val entries = ZipSupport.readEntries(bytes)
        val candidates = entries.filterKeys { path ->
            val fileName = path.substringAfterLast('/')
            val lowerPath = path.lowercase()
            !fileName.startsWith(".") &&
                !lowerPath.startsWith("__macosx/") &&
                !lowerPath.contains("/__macosx/") &&
                (lowerPath.endsWith(".xlsx") || lowerPath.endsWith(".csv"))
        }.values.toList()
        return candidates.ifEmpty { null }
    }
}

package com.zh.jianji.data.billimport

import com.zh.jianji.util.Money

private val rangeStartRegex = Regex("起始时间：\\[([^]]+)]")
private val rangeEndRegex = Regex("终止时间：\\[([^]]+)]")

/** 在表头之前的说明行里提取账单文件的「起始时间 / 终止时间」，取不到返回 null。 */
internal fun extractFileRange(rows: List<List<String>>, headerIndex: Int): Pair<Long?, Long?> {
    var start: Long? = null
    var end: Long? = null
    for (i in 0 until headerIndex) {
        val line = rows[i].joinToString(" ")
        if (start == null) start = rangeStartRegex.find(line)?.groupValues?.get(1)?.let(ExcelDate::parseText)
        if (end == null) end = rangeEndRegex.find(line)?.groupValues?.get(1)?.let(ExcelDate::parseText)
    }
    return start to end
}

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
            var payload = bytes
            // 普通 zip 压缩包：先解出第一个账单文件（xlsx 本身也是 zip，要先排除）
            if (isZip(bytes) && !XlsxReader.looksLikeXlsx(bytes)) {
                payload = extractBillFromZip(bytes) ?: return ParseResult.Failure(NO_BILL_IN_ZIP_MESSAGE)
            }
            val rows = if (isZip(payload)) {
                XlsxReader.readRows(payload)
            } else {
                CsvReader.parseCsv(CsvReader.decodeText(payload))
            }
            val bill = parseRows(rows) ?: return ParseResult.Failure(UNRECOGNIZED_MESSAGE)
            ParseResult.Success(bill)
        } catch (e: Exception) {
            ParseResult.Failure("无法读取账单文件，请确认文件未损坏且为微信或支付宝导出的原始账单（xlsx / csv / zip）")
        }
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

    /** 从压缩包里找第一个 xlsx / csv 文件（跳过目录、隐藏文件与 __MACOSX）。 */
    private fun extractBillFromZip(bytes: ByteArray): ByteArray? {
        val entries = ZipSupport.readEntries(bytes)
        val candidate = entries.entries.firstOrNull { (path, _) ->
            val fileName = path.substringAfterLast('/')
            val lowerPath = path.lowercase()
            !fileName.startsWith(".") &&
                !lowerPath.startsWith("__macosx/") &&
                !lowerPath.contains("/__macosx/") &&
                (lowerPath.endsWith(".xlsx") || lowerPath.endsWith(".csv"))
        } ?: return null
        return candidate.value
    }
}

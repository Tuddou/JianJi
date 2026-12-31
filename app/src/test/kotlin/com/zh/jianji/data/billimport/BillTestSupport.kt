package com.zh.jianji.data.billimport

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 测试辅助：构造最小 xlsx、zip 压缩包与微信账单行。 */
internal object BillTestSupport {
    const val WECHAT_HEADER_ROW = "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注"
    const val ALIPAY_HEADER_ROW = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"

    /** 0 基列号转 Excel 列名（0 -> A，26 -> AA）。 */
    private fun colName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, 'A' + (n % 26))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    /** 转义 XML 文本中的特殊字符，供生成 inlineStr 单元格使用。 */
    private fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** 把若干命名文件打成 zip 压缩包。 */
    fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** 用 inlineStr 生成最简单的 xlsx（数值也按文本写入，解析器会再按文本转换）。 */
    fun xlsxOf(rows: List<List<String>>): ByteArray {
        val sheet = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            rows.forEachIndexed { r, cells ->
                append("<row r=\"${r + 1}\">")
                cells.forEachIndexed { c, value ->
                    if (value.isNotEmpty()) {
                        append("<c r=\"${colName(c)}${r + 1}\" t=\"inlineStr\"><is><t>")
                        append(escapeXml(value))
                        append("</t></is></c>")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        return zipOf(mapOf("xl/worksheets/sheet1.xml" to sheet.toByteArray(Charsets.UTF_8)))
    }

    /** 构造微信账单数据行（11 列，顺序同真实导出）。 */
    fun wechatRow(
        time: String,
        kind: String,
        party: String,
        goods: String,
        direction: String,
        amount: String,
        status: String,
        orderId: String
    ): List<String> = listOf(time, kind, party, goods, direction, amount, "", status, orderId, "", "")
}

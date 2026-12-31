package com.zh.jianji.data.billimport

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** CSV 文本解码与解析：UTF-8 BOM / 严格 UTF-8 / GB18030 回退，引号感知状态机。 */
object CsvReader {
    private val GB18030: Charset = Charset.forName("GB18030")

    /** 字节解码：带 UTF-8 BOM 直接按 UTF-8；否则严格 UTF-8 试解，遇非法字节回退 GB18030（支付宝账单）。 */
    fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, GB18030)
        }
    }

    /** 解析 CSV 文本为行列表：支持字段内逗号、换行与 "" 转义；每个字段做 trim。 */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        val length = text.length
        var i = if (length > 0 && text[0] == '\uFEFF') 1 else 0
        while (i < length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString().trim())
                        field.setLength(0)
                    }
                    '\r' -> {
                        // \r\n 中的 \r 忽略，单独的 \r 也按换行处理
                        if (i + 1 >= length || text[i + 1] != '\n') {
                            row.add(field.toString().trim())
                            field.setLength(0)
                            rows.add(row)
                            row = ArrayList()
                        }
                    }
                    '\n' -> {
                        row.add(field.toString().trim())
                        field.setLength(0)
                        rows.add(row)
                        row = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString().trim())
            rows.add(row)
        }
        return rows
    }
}

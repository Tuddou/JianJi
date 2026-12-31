package com.zh.jianji.data.billimport

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** 最小 xlsx 读取器：读取共享字符串与第一张工作表，输出按列对齐的字符串矩阵。 */
object XlsxReader {
    private val sheetNameRegex = Regex("^xl/worksheets/sheet\\d+\\.xml$")

    /** 判断字节串是否为 xlsx（zip 内包含 xl/workbook.xml 或 xl/worksheets/ 条目）。 */
    fun looksLikeXlsx(bytes: ByteArray): Boolean = try {
        ZipSupport.readEntries(bytes).keys.any { it == "xl/workbook.xml" || it.startsWith("xl/worksheets/") }
    } catch (e: Exception) {
        false
    }

    /** 解析 xlsx 字节为行列表；结构异常时抛异常，由调用方转成友好提示。 */
    fun readRows(bytes: ByteArray): List<List<String>> {
        val entries = ZipSupport.readEntries(bytes)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetName = when {
            entries.containsKey("xl/worksheets/sheet1.xml") -> "xl/worksheets/sheet1.xml"
            else -> entries.keys.firstOrNull { sheetNameRegex.matches(it) }
                ?: throw IllegalStateException("xlsx 中找不到工作表")
        }
        return parseSheet(entries.getValue(sheetName), sharedStrings)
    }

    /** 解析共享字符串表：每个 <si> 节点的文本合并为一项，索引即单元格 t="s" 的值。 */
    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val nodes = parseXml(bytes).getElementsByTagName("si")
        val result = ArrayList<String>(nodes.length)
        for (i in 0 until nodes.length) {
            result.add(collectText(nodes.item(i)))
        }
        return result
    }

    /** 汇总节点下全部 <t> 文本（兼容富文本 <r><t>）。 */
    private fun collectText(node: Node): String {
        val builder = StringBuilder()
        val tNodes = (node as? Element)?.getElementsByTagName("t") ?: return ""
        for (i in 0 until tNodes.length) {
            builder.append(tNodes.item(i).textContent ?: "")
        }
        return builder.toString()
    }

    /** 解析工作表：按 <row> 分组、按单元格引用列号补齐空列，输出行列表。 */
    private fun parseSheet(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rowNodes = parseXml(bytes).getElementsByTagName("row")
        val rows = ArrayList<List<String>>(rowNodes.length)
        for (i in 0 until rowNodes.length) {
            val rowElement = rowNodes.item(i) as? Element ?: continue
            val cells = rowElement.getElementsByTagName("c")
            val values = ArrayList<String>()
            for (j in 0 until cells.length) {
                val cell = cells.item(j) as? Element ?: continue
                val colIndex = columnIndex(cell.getAttribute("r"))
                val target = if (colIndex >= 0) colIndex else values.size
                while (values.size < target) values.add("")
                val value = readCellValue(cell, sharedStrings)
                if (target == values.size) values.add(value) else values[target] = value
            }
            rows.add(values)
        }
        return rows
    }

    /** 单元格引用（如 "C7"）→ 0 基列号；无字母返回 -1。 */
    private fun columnIndex(ref: String): Int {
        var index = 0
        var found = false
        for (ch in ref) {
            val lower = ch.lowercaseChar()
            if (lower in 'a'..'z') {
                index = index * 26 + (lower - 'a' + 1)
                found = true
            } else {
                break
            }
        }
        return if (found) index - 1 else -1
    }

    /** 读取单元格值：s 取共享字符串、inlineStr 取内联文本、其余取 <v> 原始值。 */
    private fun readCellValue(cell: Element, sharedStrings: List<String>): String {
        return when (cell.getAttribute("t")) {
            "s" -> {
                val index = childText(cell, "v")?.trim()?.toIntOrNull() ?: return ""
                sharedStrings.getOrElse(index) { "" }
            }
            "inlineStr" -> collectText(cell)
            else -> childText(cell, "v") ?: ""
        }
    }

    /** 取直接子元素 <tag> 的文本，不存在返回 null。 */
    private fun childText(parent: Element, tag: String): String? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tag) return node.textContent ?: ""
        }
        return null
    }

    /** 用 DOM 解析 XML 字节；关闭 DOCTYPE 与外部实体防 XXE。 */
    private fun parseXml(bytes: ByteArray): Document {
        // 字节级兜底防 XXE：Android 内置解析器对未知特性会抛异常，下面的 setFeature 可能不生效，
        // 因此在解析前先按编码特征（BOM 或无 BOM 的 UTF-16 首字节）解码为文本，发现大小写不敏感的
        // <!DOCTYPE 一律拒绝；其余编码按 ISO-8859-1 还原，对 ASCII / UTF-8 字节足以匹配声明
        if (decodeXmlForScan(bytes).contains("<!DOCTYPE", ignoreCase = true)) {
            throw IllegalStateException("xlsx 包含不支持的 DOCTYPE 声明")
        }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        // 关闭 DOCTYPE 与外部实体，防 XXE（双保险）；不同解析器支持的特性名不一致，失败时忽略
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(ByteArrayInputStream(bytes)))
    }

    /**
     * 按编码特征解码 XML 字节，供 DOCTYPE 文本扫描使用。
     * 判断顺序：BOM（FF FE → UTF-16LE，FE FF → UTF-16BE）→ 无 BOM 但首字节为 `<`
     * （3C 00 → UTF-16LE，00 3C → UTF-16BE）→ 其余按 ISO-8859-1（对 ASCII / UTF-8 字节足以匹配 `<!DOCTYPE`）。
     */
    private fun decodeXmlForScan(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 1. BOM：FF FE（UTF-16LE）/ FE FF（UTF-16BE）
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, Charsets.UTF_16BE)
            // 2. 无 BOM 但首字符即 '<'：3C 00（UTF-16LE）/ 00 3C（UTF-16BE）
            if (b0 == 0x3C && b1 == 0x00) return String(bytes, Charsets.UTF_16LE)
            if (b0 == 0x00 && b1 == 0x3C) return String(bytes, Charsets.UTF_16BE)
        }
        // 3. 其余按 ISO-8859-1 还原原始字节文本
        return String(bytes, Charsets.ISO_8859_1)
    }
}

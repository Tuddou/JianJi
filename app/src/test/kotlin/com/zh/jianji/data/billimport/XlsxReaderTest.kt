package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 最小 xlsx 读取器测试：测试内用 ZipOutputStream 现造最小 xlsx。 */
class XlsxReaderTest {
    /** 字节版 zip 构造：用于写入非 UTF-8 编码的条目内容（如带 BOM 的 UTF-16 XML）。 */
    private fun zipOfBytes(entries: Map<String, ByteArray>): ByteArray {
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

    private fun zipOf(entries: Map<String, String>): ByteArray =
        zipOfBytes(entries.mapValues { it.value.toByteArray(Charsets.UTF_8) })

    @Test
    fun readRows_readsSharedStringsRichTextInlineStrAndSparseColumns() {
        val shared = """<?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>交易时间</t></si>
              <si><r><t>收</t></r><r><t>/支</t></r></si>
              <si><t>支出</t></si>
            </sst>"""
        val sheet = """<?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>商品</t></is></c></row>
              <row r="2"><c r="B2" t="s"><v>2</v></c><c r="D2"><v>12.7</v></c></row>
              <row r="3"><c r="A3" t="s"><v>1</v></c></row>
            </sheetData></worksheet>"""
        val bytes = zipOf(mapOf("xl/worksheets/sheet1.xml" to sheet, "xl/sharedStrings.xml" to shared))
        val rows = XlsxReader.readRows(bytes)
        assertEquals(listOf("交易时间", "", "商品"), rows[0])
        assertEquals(listOf("", "支出", "", "12.7"), rows[1])
        assertEquals(listOf("收/支"), rows[2])
        assertTrue(XlsxReader.looksLikeXlsx(bytes))
        assertFalse(XlsxReader.looksLikeXlsx("not a zip".toByteArray()))
    }

    @Test
    fun readRows_fallsBackToNumberedSheetWithoutSharedStrings() {
        val sheet = """<worksheet><sheetData><row r="1"><c r="A1"><v>42</v></c><c r="B1" t="inlineStr"><is><t>文本</t></is></c></row></sheetData></worksheet>"""
        val bytes = zipOf(mapOf("xl/workbook.xml" to "<workbook/>", "xl/worksheets/sheet7.xml" to sheet))
        val rows = XlsxReader.readRows(bytes)
        assertEquals(listOf("42", "文本"), rows[0])
    }

    @Test
    fun readRows_rejectsDoctype() {
        // 含 DOCTYPE / 内部实体的 sheet 必须在字节级检查阶段被拒绝，防 XXE
        val sheet = """<?xml version="1.0"?><!DOCTYPE worksheet [<!ENTITY x "boom">]><worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>&x;</t></is></c></row></sheetData></worksheet>"""
        val bytes = zipOf(mapOf("xl/worksheets/sheet1.xml" to sheet))
        assertThrows(IllegalStateException::class.java) {
            XlsxReader.readRows(bytes)
        }
    }

    @Test
    fun readRows_rejectsDoctypeInUtf16Xml() {
        // UTF-16LE（带 BOM）编码的 XML 中 ASCII 字符字节间夹 0x00，DOCTYPE 扫描必须先按编码解码再匹配
        val sheet = """<?xml version="1.0" encoding="UTF-16"?><!DOCTYPE worksheet [<!ENTITY x "boom">]><worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>&x;</t></is></c></row></sheetData></worksheet>"""
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val bytes = zipOfBytes(
            mapOf("xl/worksheets/sheet1.xml" to (bom + sheet.toByteArray(Charsets.UTF_16LE)))
        )
        assertThrows(IllegalStateException::class.java) {
            XlsxReader.readRows(bytes)
        }
    }
}

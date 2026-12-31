package com.zh.jianji.data.billimport

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.roundToLong

/** 日期换算：Excel 序列值（1899-12-30 为 0 天）与账单文本时间转本地时区毫秒。 */
object ExcelDate {
    private const val MAX_SERIAL = 2_958_465.0

    private val dateTimeFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    )

    /** 解析 Excel 序列值或 "yyyy-MM-dd HH:mm:ss" 文本为本地时区毫秒，失败返回 null。 */
    fun parse(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val serial = text.toDoubleOrNull()
        if (serial != null) {
            // isFinite() 拦截 NaN / Infinity（"NaN" 可被 toDoubleOrNull 解析为非 null）
            if (!serial.isFinite() || serial <= 0.0 || serial >= MAX_SERIAL) return null
            // 序列值表示本地墙钟时间：1899-12-30T00:00 起加四舍五入到秒的偏移，再按设备时区转时间戳
            val seconds = (serial * 86_400.0).roundToLong()
            val local = LocalDateTime.of(1899, 12, 30, 0, 0).plusSeconds(seconds)
            return local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return parseText(text)
    }

    /** 解析 "yyyy-MM-dd HH:mm:ss" / "yyyy-MM-dd HH:mm" 文本为本地时区毫秒，失败返回 null。 */
    fun parseText(text: String): Long? {
        val trimmed = text.trim()
        for (formatter in dateTimeFormatters) {
            try {
                return LocalDateTime.parse(trimmed, formatter).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            } catch (e: DateTimeParseException) {
                // 格式不匹配，继续尝试下一种
            }
        }
        return null
    }
}

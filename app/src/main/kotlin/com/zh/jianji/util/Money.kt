package com.zh.jianji.util

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * 金额工具：全部以“分”(Long) 为存储单位，避免浮点误差。
 * 键盘输入限制整数最多 7 位、小数最多 2 位，上限 9,999,999.99。
 */
object Money {
    private const val MAX_INT_DIGITS = 7
    private val plainPattern = Regex("^\\d+(\\.\\d{1,2})?$")
    private val signedPattern = Regex("^-?\\d+(\\.\\d{1,2})?$")

    /** 数字键盘追加按键，key 可为 "0"~"9"、"."、"00"、"C"(清空)。 */
    fun appendKey(current: String, key: String): String {
        if (key == "C") return "0"
        val base = current.ifEmpty { "0" }
        if (key == ".") return if (base.contains('.')) base else "$base."

        val digits = key.filter { it.isDigit() }
        if (digits.isEmpty()) return base

        val dotIndex = base.indexOf('.')
        if (dotIndex >= 0) {
            val decimals = base.length - dotIndex - 1
            val remaining = 2 - decimals
            if (remaining <= 0) return base
            return base + digits.take(remaining)
        }

        if (base == "0") return digits.trimStart('0').ifEmpty { "0" }
        val allowed = MAX_INT_DIGITS - base.length
        if (allowed <= 0) return base
        return base + digits.take(allowed)
    }

    /** 退格，删空后回到 "0"。 */
    fun backspace(current: String): String {
        val next = current.dropLast(1)
        return if (next.isEmpty() || next == "-") "0" else next
    }

    /** 解析键盘输入为分，无效或空输入返回 0。 */
    fun parseKeypadInput(input: String): Long {
        var text = input.trim()
        if (text.startsWith(".")) text = "0$text"
        if (text.endsWith(".")) text = text.dropLast(1)
        if (text.isEmpty()) return 0L
        return parseDecimalToCents(text, allowNegative = false) ?: 0L
    }

    /** 解析一般十进制金额文本为分，格式不合法或超过两位小数返回 null。 */
    fun parseDecimalToCents(raw: String, allowNegative: Boolean = false): Long? {
        val text = raw.trim().replace(",", "")
        if (text.isEmpty()) return null
        val pattern = if (allowNegative) signedPattern else plainPattern
        if (!pattern.matches(text)) return null
        return try {
            BigDecimal(text).movePointRight(2).longValueExact()
        } catch (e: ArithmeticException) {
            null
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** 分 -> 键盘输入字符串，去掉多余的 0，例如 1250 -> "12.5"、1200 -> "12"。 */
    fun centsToInput(cents: Long): String {
        val negative = cents < 0
        val abs = kotlin.math.abs(cents)
        val integer = abs / 100
        val fraction = (abs % 100).toInt()
        val body = when {
            fraction == 0 -> integer.toString()
            fraction % 10 == 0 -> "$integer.${fraction / 10}"
            else -> "$integer.${fraction.toString().padStart(2, '0')}"
        }
        return if (negative) "-$body" else body
    }

    /** 分 -> "¥1,234.50" 或 "-¥12.00"。 */
    fun format(cents: Long, withSymbol: Boolean = true): String {
        val negative = cents < 0
        val abs = kotlin.math.abs(cents)
        val integer = abs / 100
        val fraction = (abs % 100).toInt()
        val grouped = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(integer)
        val body = "$grouped.${fraction.toString().padStart(2, '0')}"
        val sign = if (negative) "-" else ""
        return sign + if (withSymbol) "¥$body" else body
    }

    /** 分 -> "12.34"（无符号无千分位，用于搜索与导入导出提示）。 */
    fun formatPlain(cents: Long): String = format(cents, withSymbol = false)
}

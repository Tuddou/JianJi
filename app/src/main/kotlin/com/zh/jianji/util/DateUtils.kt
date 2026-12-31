package com.zh.jianji.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 月份键（"yyyy-MM"），预算表和统计范围都使用它。 */
fun YearMonth.key(): String = format(DateTimeFormatter.ofPattern("yyyy-MM"))

/** 日期与月份边界工具，统一按设备本地时区计算。 */
object DateUtils {

    fun monthRange(month: YearMonth, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val start = month.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return start to end
    }

    /** 包含起止月份的连续月份范围，例如近 6 个月趋势。 */
    fun rangeForMonths(
        startMonth: YearMonth,
        endMonthInclusive: YearMonth,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val start = startMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = endMonthInclusive.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return start to end
    }

    /** 自然年范围：当年 1 月 1 日 00:00（含）到次年 1 月 1 日 00:00（不含）。 */
    fun yearRange(year: Int, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
        rangeForMonths(YearMonth.of(year, 1), YearMonth.of(year, 12), zoneId)

    fun toLocalDate(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()

    fun formatMonthTitle(month: YearMonth): String = "${month.year}年${month.monthValue}月"

    /** 首页日期胶囊文案：今天 / 昨天 / M月d日。 */
    fun formatDateChip(epochMillis: Long, today: LocalDate = LocalDate.now()): String {
        val date = toLocalDate(epochMillis)
        return when (date) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> if (date.year == today.year) {
                "${date.monthValue}月${date.dayOfMonth}日"
            } else {
                "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
            }
        }
    }

    /** 账单列表的日期分组标题，例如 "今天 · 12月30日 周三"。 */
    fun formatDayHeader(day: LocalDate, today: LocalDate = LocalDate.now()): String {
        val week = when (day.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
        val prefix = when (day) {
            today -> "今天 · "
            today.minusDays(1) -> "昨天 · "
            else -> ""
        }
        return "$prefix${day.monthValue}月${day.dayOfMonth}日 $week"
    }

    /**
     * 本地时间戳 -> Material3 DatePicker 使用的 UTC 零点毫秒。
     * DatePicker 内部按 UTC 解释 selectedDateMillis，直接传本地时间戳会偏移一天。
     */
    fun toPickerMillis(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val date = toLocalDate(epochMillis, zoneId)
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /** DatePicker 选中的 UTC 零点毫秒 -> 本地时间戳（保留当前时分秒，保证当天排序自然）。 */
    fun fromPickerMillis(
        pickerMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        time: LocalTime = LocalTime.now()
    ): Long {
        val date = Instant.ofEpochMilli(pickerMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return date.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
    }
}

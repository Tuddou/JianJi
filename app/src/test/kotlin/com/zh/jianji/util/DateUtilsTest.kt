package com.zh.jianji.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class DateUtilsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val systemZone = ZoneId.systemDefault()

    @Test
    fun monthKey_formatsYearMonth() {
        assertEquals("2026-12", YearMonth.of(2026, 12).key())
        assertEquals("2026-01", YearMonth.of(2026, 1).key())
    }

    @Test
    fun monthRange_coversWholeLocalMonth() {
        val (start, end) = DateUtils.monthRange(YearMonth.of(2026, 12), zone)
        assertEquals(LocalDate.of(2026, 12, 1), DateUtils.toLocalDate(start, zone))
        assertEquals(LocalDate.of(2027, 1, 1), DateUtils.toLocalDate(end, zone))
        assertTrue(end > start)
    }

    @Test
    fun rangeForMonths_spansSixMonths() {
        val (start, end) = DateUtils.rangeForMonths(YearMonth.of(2026, 7), YearMonth.of(2026, 12), zone)
        assertEquals(LocalDate.of(2026, 7, 1), DateUtils.toLocalDate(start, zone))
        assertEquals(LocalDate.of(2027, 1, 1), DateUtils.toLocalDate(end, zone))
    }

    @Test
    fun yearRange_coversWholeCalendarYear() {
        val (start, end) = DateUtils.yearRange(2026, zone)
        assertEquals(LocalDate.of(2026, 1, 1), DateUtils.toLocalDate(start, zone))
        assertEquals(LocalDate.of(2027, 1, 1), DateUtils.toLocalDate(end, zone))
        // 跨年后仍能完整取到上一年（2026-12-31 23:00 含在 2026 年内，2027-01-01 00:00 不含）
        val lastMoment = LocalDate.of(2026, 12, 31).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val newYear = LocalDate.of(2027, 1, 1).atTime(0, 0).atZone(zone).toInstant().toEpochMilli()
        assertTrue(lastMoment >= start && lastMoment < end)
        assertTrue(newYear >= end)
    }

    @Test
    fun formatMonthTitle_isChinese() {
        assertEquals("2026年12月", DateUtils.formatMonthTitle(YearMonth.of(2026, 12)))
    }

    @Test
    fun formatDateChip_usesRelativeNames() {
        val today = LocalDate.of(2026, 12, 31)
        fun millisAt(date: LocalDate): Long = date.atTime(12, 0).atZone(systemZone).toInstant().toEpochMilli()
        assertEquals("今天", DateUtils.formatDateChip(millisAt(today), today))
        assertEquals("昨天", DateUtils.formatDateChip(millisAt(today.minusDays(1)), today))
        assertEquals("12月1日", DateUtils.formatDateChip(millisAt(LocalDate.of(2026, 12, 1)), today))
        assertEquals("2025年12月1日", DateUtils.formatDateChip(millisAt(LocalDate.of(2025, 12, 1)), today))
    }

    @Test
    fun formatDayHeader_includesRelativePrefixAndWeekday() {
        val day = LocalDate.of(2026, 12, 30)
        assertEquals("今天 · 12月30日 周三", DateUtils.formatDayHeader(day, today = LocalDate.of(2026, 12, 30)))
        assertEquals("昨天 · 12月30日 周三", DateUtils.formatDayHeader(day, today = LocalDate.of(2026, 12, 31)))
        assertEquals("12月30日 周三", DateUtils.formatDayHeader(day, today = LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun pickerConversions_roundTripLocalDate() {
        val millis = LocalDate.of(2026, 12, 31).atTime(23, 30).atZone(zone).toInstant().toEpochMilli()
        val picker = DateUtils.toPickerMillis(millis, zone)
        assertEquals(
            LocalDate.of(2026, 12, 31).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            picker
        )
        val back = DateUtils.fromPickerMillis(picker, zone, LocalTime.of(8, 15))
        assertEquals(LocalDate.of(2026, 12, 31), DateUtils.toLocalDate(back, zone))
        assertEquals(LocalTime.of(8, 15), Instant.ofEpochMilli(back).atZone(zone).toLocalTime())
    }
}

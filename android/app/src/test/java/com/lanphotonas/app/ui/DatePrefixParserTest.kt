package com.lanphotonas.app.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatePrefixParserTest {
    @Test
    fun parsesSingleCompactAndIsoDates() {
        assertEquals(
            LocalDate.of(2026, 11, 20) to LocalDate.of(2026, 11, 20),
            parseDatePrefix("20261120-北京旅游"),
        )
        assertEquals(
            LocalDate.of(2026, 11, 20) to LocalDate.of(2026, 11, 20),
            parseDatePrefix("2026-11-20-北京旅游"),
        )
    }

    @Test
    fun parsesRangePrefixes() {
        assertEquals(
            LocalDate.of(2026, 11, 20) to LocalDate.of(2026, 11, 23),
            parseDatePrefix("20261120_20261123-三亚游"),
        )
        assertEquals(
            LocalDate.of(2026, 11, 20) to LocalDate.of(2026, 11, 23),
            parseDatePrefix("20261120-20261123-三亚游"),
        )
    }

    @Test
    fun capsRangesToFifteenDays() {
        assertEquals(
            LocalDate.of(2026, 11, 20) to LocalDate.of(2026, 12, 4),
            parseDatePrefix("20261120-20261231-长途旅行"),
        )
    }

    @Test
    fun rejectsInvalidOrReversedDates() {
        assertNull(parseDatePrefix("20260230-无效日期"))
        assertNull(parseDatePrefix("20261123-20261120-反向"))
        assertNull(parseDatePrefix("北京旅游"))
    }
}

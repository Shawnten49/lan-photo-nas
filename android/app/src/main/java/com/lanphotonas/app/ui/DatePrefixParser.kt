package com.lanphotonas.app.ui

import java.time.DateTimeException
import java.time.LocalDate

private val compactRangePrefix =
    Regex("""^(\d{8})[_-](\d{8})(?=\D|$)""")
private val compactSinglePrefix =
    Regex("""^(\d{8})(?=\D|$)""")
private val isoDatePrefix =
    Regex("""^(\d{4})-(\d{2})-(\d{2})(?=\D|$)""")

/**
 * Parses a date or inclusive date range from the beginning of an archive folder
 * name. A parsed range is capped to 15 inclusive calendar days.
 */
fun parseDatePrefix(input: String): Pair<LocalDate, LocalDate>? {
    val value = input.trim()
    if (value.isEmpty()) return null

    compactRangePrefix.find(value)?.let { match ->
        val start = parseCompactDate(match.groupValues[1]) ?: return null
        val end = parseCompactDate(match.groupValues[2]) ?: return null
        if (end.isBefore(start)) return null
        val maxEnd = start.plusDays(MAX_ARCHIVE_SPAN_DAYS - 1L)
        return start to if (end.isAfter(maxEnd)) maxEnd else end
    }

    compactSinglePrefix.find(value)?.let { match ->
        val date = parseCompactDate(match.groupValues[1]) ?: return null
        return date to date
    }

    isoDatePrefix.find(value)?.let { match ->
        val date = safeDate(
            match.groupValues[1].toInt(),
            match.groupValues[2].toInt(),
            match.groupValues[3].toInt(),
        ) ?: return null
        return date to date
    }

    return null
}

private fun parseCompactDate(value: String): LocalDate? = safeDate(
    value.substring(0, 4).toInt(),
    value.substring(4, 6).toInt(),
    value.substring(6, 8).toInt(),
)

private fun safeDate(year: Int, month: Int, day: Int): LocalDate? =
    try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }

const val MAX_ARCHIVE_SPAN_DAYS = 15L

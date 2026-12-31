package com.studymate.app.data

import java.time.YearMonth
import java.time.temporal.ChronoUnit

fun dueAmount(fee: Long, joined: String, now: YearMonth, paid: Long): Long {
    val months = ChronoUnit.MONTHS.between(YearMonth.parse(joined), now) + 1
    return fee * months.coerceAtLeast(0) - paid
}

package com.studymate.app.data

import java.time.LocalDate

/** day is 1..7 for a weekly activity; date is set for a one-date activity. */
data class Slot(val id: String, val title: String, val start: Int, val end: Int, val category: String,
    val day: Int, val date: String, val replaces: String)

/** A finish at or before the start runs past midnight, so it covers both ends of the day. */
fun Slot.minutes(): List<Int> = if (end > start) (start until end).toList() else (start until 1440) + (0 until end)

fun overlaps(a: Slot, b: Slot) = a.minutes().toHashSet().let { set -> b.minutes().any { it in set } }

/** One-date activities win over weekly ones they replace or overlap. */
fun dayPlan(all: List<Slot>, date: LocalDate): List<Slot> {
    val dated = all.filter { it.date == date.toString() }
    val own = dated.filter { it.category != "Removed" }
    val replaced = dated.map { it.replaces }.toSet()
    val weekly = all.filter { w ->
        w.date.isEmpty() && w.day == date.dayOfWeek.value && w.id !in replaced && own.none { overlaps(it, w) }
    }
    return (own + weekly).sortedBy { it.start }
}

/** Minutes per category over 24 hours; whatever is left is Free. */
fun distribution(plan: List<Slot>): Map<String, Int> {
    val day = Array(1440) { "Free" }
    plan.forEach { s -> s.minutes().forEach { day[it] = s.category } }
    return day.toList().groupingBy { it }.eachCount()
}

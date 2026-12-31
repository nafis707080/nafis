package com.studymate.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.studymate.app.data.Attendance
import java.time.YearMonth

@Composable
fun AttendanceCalendar(days: List<Attendance>) {
  var offset by remember { mutableIntStateOf(0) }
  val month = YearMonth.now().plusMonths(offset.toLong())
  val marks = days.associate { it.date to it.status.take(1) }
  val blanks = (month.atDay(1).dayOfWeek.value + 1) % 7 // Saturday first
  val cells = List(blanks) { 0 } + (1..month.lengthOfMonth()).toList()
  Row {
    TextButton({ offset-- }) { Text("‹") }
    TextButton({ offset = 0 }) { Text(month.toString()) }
    TextButton({ offset++ }) { Text("›") }
  }
  Row { listOf("Sa", "Su", "Mo", "Tu", "We", "Th", "Fr").forEach { Text(it, Modifier.weight(1f)) } }
  cells.chunked(7).forEach { week ->
    Row {
      week.forEach { d ->
        Text(if (d == 0) "" else "$d ${marks[month.atDay(d).toString()] ?: ""}", Modifier.weight(1f))
      }
      repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
    }
  }
  Text("P present, A absent, C cancelled, R rescheduled", style = MaterialTheme.typography.bodySmall)
}

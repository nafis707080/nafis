package com.studymate.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.studymate.app.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

val week = listOf(6, 7, 1, 2, 3, 4, 5) // Saturday first
fun dayName(day: Int) = DayOfWeek.of(day).name.take(3)
fun time12(time: String): String = if (time.isEmpty()) "" else
  LocalTime.parse(time).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

@Composable
fun TimeButton(label: String, time: String, onChange: (String) -> Unit) {
  val context = LocalContext.current
  OutlinedButton({
    val start = if (time.isEmpty()) LocalTime.of(16, 0) else LocalTime.parse(time)
    TimePickerDialog(context, { _, h, m -> onChange(String.format(Locale.US, "%02d:%02d", h, m)) },
      start.hour, start.minute, false).show()
  }) { Text("$label: ${time12(time).ifEmpty { "select" }}") }
}

@Composable
fun DateButton(label: String, date: String, onChange: (String) -> Unit) {
  val context = LocalContext.current
  OutlinedButton({
    val d = LocalDate.parse(date)
    DatePickerDialog(context, { _, y, m, day -> onChange(LocalDate.of(y, m + 1, day).toString()) },
      d.year, d.monthValue - 1, d.dayOfMonth).show()
  }) { Text("$label: $date") }
}

@Composable
fun DayTimeFields(days: Set<Int>, start: String, end: String,
  onDays: (Set<Int>) -> Unit, onStart: (String) -> Unit, onEnd: (String) -> Unit) {
  Text("Class days")
  LazyRow {
    items(week) { d ->
      FilterChip(d in days, { onDays(if (d in days) days - d else days + d) }, { Text(dayName(d)) }, Modifier.padding(end = 4.dp))
    }
  }
  TimeButton("Start", start, onStart)
  TimeButton("Finish", end, onEnd)
  if (start.isNotEmpty() && end.isNotEmpty() && end <= start) Text("Finish must be after start", color = MaterialTheme.colorScheme.error)
}

fun slotsFor(studentId: String, days: Set<Int>, start: String, end: String) =
  days.map { Schedule(UUID.randomUUID().toString(), studentId, it, start, end) }

@Composable
fun ScheduleSection(studentId: String, slots: List<Schedule>, onAdd: (List<Schedule>) -> Unit, onRemove: (Schedule) -> Unit) {
  var days by remember(studentId) { mutableStateOf(setOf<Int>()) }
  var start by rememberSaveable(studentId) { mutableStateOf("") }
  var end by rememberSaveable(studentId) { mutableStateOf("") }
  Text("Teaching schedule", style = MaterialTheme.typography.titleMedium)
  slots.sortedWith(compareBy({ week.indexOf(it.day) }, { it.startTime })).forEach { s ->
    Row {
      Text("${dayName(s.day)} ${time12(s.startTime)} to ${time12(s.endTime).ifEmpty { "?" }}", Modifier.weight(1f))
      TextButton({ onRemove(s) }) { Text("Remove") }
    }
  }
  DayTimeFields(days, start, end, { days = it }, { start = it }, { end = it })
  TextButton({
    onAdd(slotsFor(studentId, days, start, end).filter { n -> slots.none { it.day == n.day && it.startTime == n.startTime } })
    days = emptySet()
  }, enabled = days.isNotEmpty() && start.isNotEmpty() && end > start) { Text("Add class time") }
}

fun writeInvoice(context: Context, uri: Uri, student: Student, payment: Payment, due: Long) {
  val document = PdfDocument()
  try {
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val paint = Paint().apply { textSize = 16f; isAntiAlias = true }
    listOf("StudyMate payment receipt", "", "Student: ${student.name}", "Class: ${student.className}",
      "Payment reference: ${payment.id.take(8).uppercase()}", "Payment date: ${payment.date}",
      "Month: ${payment.date.take(7)}", "Amount paid: ৳${payment.amount}", "Method: ${payment.method}", "",
      if (due >= 0) "Balance due today: ৳$due" else "Advance paid: ৳${-due}"
    ).forEachIndexed { i, line -> page.canvas.drawText(line, 50f, 70f + i * 28f, paint) }
    document.finishPage(page)
    context.contentResolver.openOutputStream(uri, "wt")!!.use { document.writeTo(it) }
  } finally { document.close() }
}

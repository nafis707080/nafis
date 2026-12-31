package com.studymate.app.ui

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
import androidx.compose.ui.unit.dp
import com.studymate.app.data.*
import java.time.DayOfWeek
import java.util.UUID

private val week = listOf(6, 7, 1, 2, 3, 4, 5) // Saturday first
fun dayName(day: Int) = DayOfWeek.of(day).name.take(3)
private val timePattern = Regex("([01]\\d|2[0-3]):[0-5]\\d")

@Composable
fun ScheduleSection(studentId: String, slots: List<Schedule>, onAdd: (Schedule) -> Unit, onRemove: (Schedule) -> Unit) {
  var day by rememberSaveable { mutableIntStateOf(6) }
  var start by rememberSaveable { mutableStateOf("") }
  var end by rememberSaveable { mutableStateOf("") }
  Text("Teaching schedule", style = MaterialTheme.typography.titleMedium)
  slots.sortedWith(compareBy({ week.indexOf(it.day) }, { it.startTime })).forEach { s ->
    Row {
      Text("${dayName(s.day)} ${s.startTime} ${s.endTime}", Modifier.weight(1f))
      TextButton({ onRemove(s) }) { Text("Remove") }
    }
  }
  LazyRow {
    items(week) { FilterChip(day == it, { day = it }, { Text(dayName(it)) }, Modifier.padding(end = 4.dp)) }
  }
  OutlinedTextField(start, { start = it }, label = { Text("Start (24h, 16:30)") })
  OutlinedTextField(end, { end = it }, label = { Text("End (optional)") })
  val valid = timePattern.matches(start) && (end.isEmpty() || timePattern.matches(end) && end > start)
  TextButton({ onAdd(Schedule(UUID.randomUUID().toString(), studentId, day, start, end)); start = ""; end = "" }, enabled = valid) { Text("Add class time") }
}

fun writeInvoice(context: Context, uri: Uri, student: Student, payment: Payment, due: Long) {
  val document = PdfDocument()
  try {
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val paint = Paint().apply { textSize = 16f; isAntiAlias = true }
    listOf("StudyMate payment invoice", "", "Student: ${student.name}", "Class: ${student.className}",
      "Payment reference: ${payment.id.take(8).uppercase()}", "Payment date: ${payment.date}",
      "Month: ${payment.date.take(7)}", "Amount paid: ৳${payment.amount}", "Method: ${payment.method}", "",
      if (due >= 0) "Balance due today: ৳$due" else "Advance paid: ৳${-due}"
    ).forEachIndexed { i, line -> page.canvas.drawText(line, 50f, 70f + i * 28f, paint) }
    document.finishPage(page)
    context.contentResolver.openOutputStream(uri, "wt")!!.use { document.writeTo(it) }
  } finally { document.close() }
}

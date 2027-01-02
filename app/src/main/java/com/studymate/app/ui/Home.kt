package com.studymate.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(bank: QuestionRepository, library: NoteRepository,
  tuition: TuitionRepository, center: ExamRepository) : ViewModel() {
  val questions = bank.questions
  val notes = library.dao.all()
  val students = tuition.dao.students()
  val exams = center.exams
}

@Composable
fun Dashboard(vm: HomeViewModel = hiltViewModel(), go: (String) -> Unit) {
  val notes by vm.notes.collectAsState(emptyList())
  val exams by vm.exams.collectAsState(emptyList())
  val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
  LazyColumn(Modifier.fillMaxSize()) {
    item { TodayClasses() }
    item { RecentActivity() }
    item { Upcoming({ go("Reminders") }) }
    item { TuitionSummary() }
    item {
      Row(pad, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ go("Exams") }) { Text("Exam") }
        Button({ go("Library") }) { Text("Library") }
        Button({ go("Tuition") }) { Text("Tuition") }
      }
      Button({ go("Schedule") }, pad) { Text("Daily schedule") }
      Text("Recent exams", pad, style = MaterialTheme.typography.titleMedium)
    }
    items(exams.take(3)) { Text(it.title + if (it.submitted) ": ${it.score} / ${it.total}" else if (org.json.JSONObject(it.answers).optBoolean("custom")) ": offline paper" else ": in progress", pad) }
    item { Text("Recent notes", pad, style = MaterialTheme.typography.titleMedium) }
    items(notes.sortedByDescending { it.modifiedAt }.take(3)) { Text(it.title, pad) }
  }
}

@Composable
private fun TodayClasses(vm: TuitionViewModel = hiltViewModel()) {
  val students by vm.students.collectAsState(emptyList())
  val schedules by vm.schedules.collectAsState(emptyList())
  val attendance by vm.attendance.collectAsState(emptyList())
  var moving by remember { mutableStateOf("") }
  val date = java.time.LocalDate.now()
  val today = date.toString()
  val marks = attendance.filter { it.date == today }.associateBy { it.studentId }
  val sessions = students.filter { it.active }.mapNotNull { s ->
    val times = schedules.filter { it.studentId == s.id && it.day == date.dayOfWeek.value }.map { time12(it.startTime) } +
      attendance.filter { it.studentId == s.id && it.newDate == today }.map { time12(it.newStart) + " (rescheduled)" }
    if (times.isEmpty()) null else s to times.joinToString()
  }
  fun count(status: String) = sessions.count { marks[it.first.id]?.status == status }
  Column(Modifier.padding(horizontal = 16.dp)) {
    Text("Today's tuitions: ${sessions.size}", style = MaterialTheme.typography.titleMedium)
    Text("Present ${count("Present")}, cancelled ${count("Cancelled")}, rescheduled ${count("Rescheduled")}, pending ${sessions.count { marks[it.first.id] == null }}")
    sessions.forEach { (s, times) ->
      Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
          Text("${s.name}, $times")
          Text(marks[s.id]?.status ?: "Pending")
          Row {
            TextButton({ vm.mark(s.id, "Present", "") }) { Text("Present") }
            TextButton({ vm.mark(s.id, "Cancelled", "") }) { Text("Cancelled") }
            TextButton({ moving = s.id }) { Text("Reschedule") }
          }
        }
      }
    }
  }
  if (moving.isNotEmpty()) {
    var newDate by remember(moving) { mutableStateOf(today) }
    var start by remember(moving) { mutableStateOf("") }
    var end by remember(moving) { mutableStateOf("") }
    var reason by remember(moving) { mutableStateOf("") }
    AlertDialog(onDismissRequest = { moving = "" }, title = { Text("Reschedule to") },
      text = { Column {
        DateButton("Date", newDate) { newDate = it }
        TimeButton("Start", start) { start = it }
        TimeButton("Finish", end) { end = it }
        OutlinedTextField(reason, { reason = it }, label = { Text("Reason (optional)") })
      } },
      confirmButton = { TextButton({ vm.mark(moving, "Rescheduled", "", newDate, start, end, reason); moving = "" },
        enabled = start.isNotEmpty() && end > start) { Text("Save") } },
      dismissButton = { TextButton({ moving = "" }) { Text("Cancel") } })
  }
}

@Composable
private fun RecentActivity(vm: TuitionViewModel = hiltViewModel()) {
  val students by vm.students.collectAsState(emptyList())
  val payments by vm.payments.collectAsState(emptyList())
  val attendance by vm.attendance.collectAsState(emptyList())
  val names = students.associate { it.id to it.name }
  val recent = (payments.map { it.date to "${names[it.studentId].orEmpty()} paid ৳${it.amount}" } +
    attendance.map { it.date to "${names[it.studentId].orEmpty()}: ${it.status}" }).sortedByDescending { it.first }.take(5)
  Column(Modifier.padding(horizontal = 16.dp)) {
    if (recent.isNotEmpty()) Text("Recent activity", style = MaterialTheme.typography.titleMedium)
    recent.forEach { Text("${it.first}  ${it.second}") }
  }
}

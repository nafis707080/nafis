package com.studymate.app.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.cancelAlarm
import com.studymate.app.schedule
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private fun at(millis: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
fun reminderLine(r: Reminder): String {
  val time = at(r.remindAt)
  val alarm = "${time.toLocalDate()} ${time12(time.toLocalTime().toString().take(5))}"
  return if (r.kind == "Exam") "${r.title}: ${r.student} ${r.subject}, exam ${r.examDate} ${time12(r.examTime)}, alarm $alarm"
  else "${r.title}: $alarm"
}

@HiltViewModel
class ReminderViewModel @Inject constructor(repo: ReminderRepository, tuition: TuitionRepository,
  @ApplicationContext private val context: Context) : ViewModel() {
  private val dao = repo.dao
  val reminders = dao.all()
  val students = tuition.dao.students()
  init { viewModelScope.launch { dao.all().first().forEach { schedule(context, it) } } }
  fun save(r: Reminder) = viewModelScope.launch { dao.save(r); schedule(context, r) }
  fun delete(r: Reminder) = viewModelScope.launch { cancelAlarm(context, r.id); dao.delete(r) }
}

@Composable
fun RemindersScreen(vm: ReminderViewModel = hiltViewModel()) {
  val reminders by vm.reminders.collectAsState(emptyList())
  val students by vm.students.collectAsState(emptyList())
  var editing by remember { mutableStateOf<Reminder?>(null) }
  var deleting by remember { mutableStateOf<Reminder?>(null) }
  val permission = rememberLauncherForActivityResult(RequestPermission()) { }
  LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
  fun blank(kind: String) = Reminder(UUID.randomUUID().toString(), kind, "", "", "", "", "",
    LocalDate.now().plusDays(1).toString(), "10:00", System.currentTimeMillis() + 3_600_000, false)

  LazyColumn(Modifier.fillMaxSize()) {
    item {
      Row(pad, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ editing = blank("Exam") }) { Text("＋ Exam alarm") }
        Button({ editing = blank("Reminder") }) { Text("＋ Reminder") }
      }
      if (reminders.isEmpty()) Text("No reminders yet.", pad)
    }
    items(reminders, key = { it.id }) { r ->
      Card(pad) {
        Column(Modifier.padding(12.dp)) {
          Text(reminderLine(r))
          if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall)
          Row {
            TextButton({ vm.save(r.copy(done = !r.done)) }) { Text(if (r.done) "✓ Completed" else "Mark completed") }
            TextButton({ editing = r }) { Text("Edit") }
            TextButton({ deleting = r }) { Text("Delete") }
          }
        }
      }
    }
  }
  deleting?.let { r ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${r.title}?") },
      confirmButton = { TextButton({ vm.delete(r); deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
  editing?.let { r ->
    var draft by remember(r.id) { mutableStateOf(r) }
    val time = at(draft.remindAt)
    fun setAlarm(d: LocalDate, t: LocalTime) {
      draft = draft.copy(remindAt = d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }
    AlertDialog(onDismissRequest = { editing = null }, title = { Text(if (r.kind == "Exam") "Exam alarm" else "Reminder") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          OutlinedTextField(draft.title, { draft = draft.copy(title = it) }, label = { Text("Title") })
          if (r.kind == "Exam") {
            Choice("Student", students.map { it.name }, draft.student) { draft = draft.copy(student = it) }
            OutlinedTextField(draft.student, { draft = draft.copy(student = it) }, label = { Text("Student or group") })
            Choice("Class", (1..12).map { "$it" } + listOf("Admission", "Honours", "BCS"), draft.className) { draft = draft.copy(className = it) }
            OutlinedTextField(draft.subject, { draft = draft.copy(subject = it) }, label = { Text("Subject") })
            DateButton("Exam date", draft.examDate) { draft = draft.copy(examDate = it) }
            TimeButton("Exam starts", draft.examTime) { draft = draft.copy(examTime = it) }
          }
          OutlinedTextField(draft.note, { draft = draft.copy(note = it) }, label = { Text("Description") })
          DateButton("Alarm date", time.toLocalDate().toString()) { setAlarm(LocalDate.parse(it), time.toLocalTime()) }
          TimeButton("Alarm time", time.toLocalTime().toString().take(5)) { setAlarm(time.toLocalDate(), LocalTime.parse(it)) }
          if (draft.remindAt <= System.currentTimeMillis()) Text("This time has passed, so no alarm will ring.", color = MaterialTheme.colorScheme.error)
        }
      },
      confirmButton = { TextButton({ vm.save(draft.copy(done = false)); editing = null }, enabled = draft.title.isNotBlank()) { Text("Save") } },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

@Composable
fun Upcoming(open: () -> Unit, vm: ReminderViewModel = hiltViewModel()) {
  val reminders by vm.reminders.collectAsState(emptyList())
  Column(Modifier.padding(horizontal = 16.dp)) {
    Button(open) { Text("Exam alarms and reminders") }
    reminders.filter { !it.done }.take(5).forEach { Text(reminderLine(it)) }
  }
}

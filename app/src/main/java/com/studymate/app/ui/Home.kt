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
  val questions by vm.questions.collectAsState(emptyList())
  val notes by vm.notes.collectAsState(emptyList())
  val students by vm.students.collectAsState(emptyList())
  val exams by vm.exams.collectAsState(emptyList())
  var search by rememberSaveable { mutableStateOf("") }
  val query = search.trim()
  // Each result is a label, a line of text and the tab that holds it.
  val results = if (query.isEmpty()) emptyList() else
    questions.filter { it.text.contains(query, true) }.map { Triple("Question", it.text, "Library") } +
    notes.filter { "${it.title} ${it.body}".contains(query, true) }.map { Triple("Note", it.title, "Library") } +
    students.filter { "${it.name} ${it.phone}".contains(query, true) }.map { Triple("Student", it.name, "Tuition") } +
    exams.filter { it.title.contains(query, true) }.map { Triple("Exam", it.title, "Exams") }
  val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
  LazyColumn(Modifier.fillMaxSize()) {
    item {
      OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().then(pad), label = { Text("Search everything") })
    }
    if (query.isNotEmpty()) {
      if (results.isEmpty()) item { Text("Nothing found", pad) }
      items(results) { (kind, text, tab) ->
        ListItem(headlineContent = { Text(text) }, supportingContent = { Text(kind) },
          trailingContent = { TextButton({ go(tab) }) { Text("Go to $tab") } })
      }
    } else {
      item { TuitionSummary() }
      item {
        Row(pad, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button({ go("Exams") }) { Text("Exam") }
          Button({ go("Library") }) { Text("Library") }
          Button({ go("Tuition") }) { Text("Attendance / Pay") }
        }
        Text("Total exams: ${exams.size}", pad)
        Text("Recent exams", pad, style = MaterialTheme.typography.titleMedium)
      }
      items(exams.take(3)) { Text("${it.title}: ${if (!it.submitted) "in progress" else if (pending(it.questions(), org.json.JSONObject(it.answers))) "pending evaluation" else "${it.score} / ${it.total}"}", pad) }
      item { Text("Recent notes", pad, style = MaterialTheme.typography.titleMedium) }
      items(notes.sortedByDescending { it.modifiedAt }.take(3)) { Text(it.title, pad) }
    }
  }
}

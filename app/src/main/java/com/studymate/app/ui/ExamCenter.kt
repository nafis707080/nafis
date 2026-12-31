package com.studymate.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@HiltViewModel
class ExamViewModel @Inject constructor(private val repo: ExamRepository, private val bank: QuestionRepository) : ViewModel() {
  val exams = repo.exams
  var message by mutableStateOf("")

  fun start(subject: String, count: Int, minutes: Int, onReady: (String) -> Unit) = viewModelScope.launch {
    val pool = bank.questions.first().filter { it.type == "MCQ" && (subject.isBlank() || it.subject.equals(subject.trim(), true)) }
    if (count < 1 || minutes < 1) message = "Enter a question count and minutes above 0"
    else if (pool.size < count) message = "Only ${pool.size} MCQs available. Import more or ask for fewer."
    else {
      val picked = pool.shuffled().take(count)
      val id = UUID.randomUUID().toString()
      repo.create(Exam(id, "${subject.ifBlank { "Mixed" }} MCQ exam", JSONArray(picked.map { JSONObject(it.json) }).toString(),
        "{}", System.currentTimeMillis() + minutes * 60_000L, false, 0.0, picked.sumOf { it.marks }))
      message = ""
      onReady(id)
    }
  }

  fun choose(exam: Exam, index: Int, label: String, multiple: Boolean) = viewModelScope.launch {
    val answers = JSONObject(exam.answers)
    val old = chosenLabels(answers, index)
    val new = if (!multiple) setOf(label) else if (label in old) old - label else old + label
    repo.save(exam.id, answers.put("$index", JSONArray(new.toList())).toString())
  }

  fun submit(id: String) = viewModelScope.launch { repo.submit(id) }
}

@Composable
fun ExamCenter(vm: ExamViewModel = hiltViewModel()) {
  val exams by vm.exams.collectAsState(emptyList())
  var openId by rememberSaveable { mutableStateOf("") }
  var subject by rememberSaveable { mutableStateOf("") }
  var count by rememberSaveable { mutableStateOf("10") }
  var minutes by rememberSaveable { mutableStateOf("10") }
  val exam = exams.firstOrNull { it.id == openId }
  if (exam != null) {
    BackHandler { openId = "" }
    if (exam.submitted) Result(exam) { openId = "" } else Running(exam, vm)
    return
  }
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      Text("New random MCQ exam", style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text("Subject (empty = all)") })
      OutlinedTextField(count, { count = it }, Modifier.fillMaxWidth(), label = { Text("Number of questions") })
      OutlinedTextField(minutes, { minutes = it }, Modifier.fillMaxWidth(), label = { Text("Minutes") })
      Button({ vm.start(subject, count.toIntOrNull() ?: 0, minutes.toIntOrNull() ?: 0) { openId = it } }) { Text("Start exam") }
      if (vm.message.isNotEmpty()) Text(vm.message, color = MaterialTheme.colorScheme.error)
    }
    items(exams, key = { it.id }) { e ->
      ListItem(headlineContent = { Text(e.title) },
        supportingContent = { Text(if (e.submitted) "Score ${e.score} / ${e.total}" else "In progress") },
        trailingContent = { TextButton({ openId = e.id }) { Text(if (e.submitted) "Review" else "Resume") } })
    }
  }
}

@Composable
private fun Running(exam: Exam, vm: ExamViewModel) {
  val questions = remember(exam.id) { exam.questions() }
  var index by rememberSaveable(exam.id) { mutableIntStateOf(0) }
  var confirm by remember { mutableStateOf(false) }
  var left by remember { mutableLongStateOf(exam.endAt - System.currentTimeMillis()) }
  LaunchedEffect(exam.id) {
    while (true) {
      left = exam.endAt - System.currentTimeMillis()
      if (left <= 0) break
      delay(500)
    }
    vm.submit(exam.id)
  }
  val answers = JSONObject(exam.answers)
  val q = questions[index]
  val multiple = q.optString("answer_mode") == "MULTIPLE" || correctLabels(q).size > 1
  val chosen = chosenLabels(answers, index)
  val seconds = left.coerceAtLeast(0) / 1000
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      Text("Time left %d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.titleLarge)
      LazyRow {
        items(questions.size) { i ->
          TextButton({ index = i }) { Text((if (chosenLabels(answers, i).isEmpty()) "${i + 1}" else "${i + 1} ✓")) }
        }
      }
      Text("${index + 1}. ${q.optString("question")}", Modifier.padding(vertical = 8.dp))
    }
    items(q.optJSONArray("options").objects().filterNotNull()) { o ->
      val label = o.optString("label")
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (multiple) Checkbox(label in chosen, { vm.choose(exam, index, label, true) })
        else RadioButton(label in chosen, { vm.choose(exam, index, label, false) })
        Text("$label. ${o.optString("text")}")
      }
    }
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ index-- }, enabled = index > 0) { Text("Previous") }
        OutlinedButton({ index++ }, enabled = index < questions.lastIndex) { Text("Next") }
        Button({ confirm = true }) { Text("Submit") }
      }
    }
  }
  if (confirm) {
    val unanswered = questions.indices.count { chosenLabels(answers, it).isEmpty() }
    AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Submit exam?") },
      text = { Text("$unanswered unanswered") },
      confirmButton = { TextButton({ confirm = false; vm.submit(exam.id) }) { Text("Submit") } },
      dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
  }
}

@Composable
private fun Result(exam: Exam, onClose: () -> Unit) {
  val answers = JSONObject(exam.answers)
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      Text("Score ${exam.score} / ${exam.total}", style = MaterialTheme.typography.headlineSmall)
      TextButton(onClose) { Text("Back to exams") }
    }
    itemsIndexed(exam.questions()) { i, q ->
      Column(Modifier.padding(vertical = 8.dp)) {
        Text("${i + 1}. ${q.optString("question")}")
        q.optJSONArray("options").objects().filterNotNull().forEach {
          Text("${it.optString("label")}. ${it.optString("text")}")
        }
        Text("Your answer: ${chosenLabels(answers, i).joinToString().ifEmpty { "none" }}. Correct: ${correctLabels(q).joinToString()}")
        if (q.optString("explanation").isNotBlank()) Text(q.optString("explanation"))
        HorizontalDivider()
      }
    }
  }
}

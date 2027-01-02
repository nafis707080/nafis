package com.studymate.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateListOf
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
class ExamViewModel @Inject constructor(private val repo: ExamRepository, private val bank: QuestionRepository,
  tuition: TuitionRepository) : ViewModel() {
  val students = tuition.dao.students()
  val questions = bank.questions
  val exams = repo.exams
  var message by mutableStateOf("")

  fun start(student: String, chapter: String, level: String, subject: String, counts: Map<String, Int>, minutes: Int, onReady: (String) -> Unit) = viewModelScope.launch {
    val all = bank.questions.first().filter { (it.type != "MCQ" || correctLabels(JSONObject(it.json)).isNotEmpty()) &&
      (subject.isBlank() || it.subject.equals(subject.trim(), true)) &&
      (chapter.isBlank() || it.chapter.equals(chapter.trim(), true)) && (level.isEmpty() || it.difficulty == level) }
    val short = counts.filter { (type, n) -> all.count { it.type == type } < n }
    if (counts.values.any { it < 0 } || counts.values.sum() < 1 || minutes < 1) message = "Enter at least one question and minutes above 0"
    else if (short.isNotEmpty()) message = "Not enough questions. Available: " +
      short.keys.joinToString { type -> "$type ${all.count { it.type == type }}" }
    else {
      val picked = counts.flatMap { (type, n) -> all.filter { it.type == type }.shuffled().take(n) }
      message = ""
      onReady(create(student, "${subject.ifBlank { "Mixed" }} exam", picked, minutes))
    }
  }

  private suspend fun create(student: String, title: String, picked: List<Question>, minutes: Int): String {
    val id = UUID.randomUUID().toString()
    repo.create(Exam(id, title, JSONArray(picked.map { JSONObject(it.json) }).toString(),
      "{}", System.currentTimeMillis() + minutes * 60_000L, false, 0.0, picked.sumOf { it.marks }))
    return id
  }

  fun startManual(student: String, title: String, selected: List<Question>, minutes: Int,
    marks: Map<String, String>, onReady: (String) -> Unit) =
    viewModelScope.launch {
      val picked = selected.map { q ->
        val value = marks[q.uid]?.toDoubleOrNull()
        if (q.type == "CQ" || value == null || value <= 0) q
        else q.copy(marks = value, json = JSONObject(q.json).put("marks", value).toString())
      }
      if (picked.isEmpty() || minutes < 1) message = "Select questions and enter minutes above 0"
      else { message = ""; onReady(create(student, title.ifBlank { "Custom exam" }, picked, minutes)) }
    }

  fun review(id: String, index: Int, on: Boolean) = viewModelScope.launch { repo.edit(id, false) { it.put("r:$index", on) } }

  fun choose(exam: Exam, index: Int, label: String, multiple: Boolean) = viewModelScope.launch {
    repo.edit(exam.id, false) { answers ->
      val old = chosenLabels(answers, index)
      val new = if (!multiple) setOf(label) else if (label in old) old - label else old + label
      answers.put("$index", JSONArray(new.toList()))
    }
  }

  fun write(id: String, key: String, value: String) = viewModelScope.launch { repo.edit(id, false) { it.put(key, value) } }

  fun mark(id: String, key: String, marks: Double, feedback: String) = viewModelScope.launch {
    repo.edit(id, true) { it.put("m:$key", marks).put("f:$key", feedback) }
  }

  val paper = mutableStateListOf<String>()
  var draft by mutableStateOf<Draft?>(null)

  fun addDraft() {
    val result = draft?.validated() ?: return
    val parsed = result.valid.firstOrNull()
    if (parsed == null) message = result.errors.joinToString()
    else { paper.add(parsed.json.toString()); draft = null; message = "Question added" }
  }

  fun addJson(text: String, cls: String, subject: String, chapter: String): Boolean {
    val result = try {
      val root = JSONObject(text)
      mapOf("class" to cls, "subject" to subject, "chapter" to chapter).forEach { (k, v) -> if (!root.has(k)) root.put(k, v) }
      parseSet(root.toString())
    } catch (e: Exception) { ParseResult(errors = listOf("JSON rejected: ${e.message}")) }
    val ok = result.errors.isEmpty() && result.valid.isNotEmpty()
    if (ok) paper.addAll(result.valid.map { it.json.toString() })
    message = if (ok) "Imported ${result.valid.size}" else result.errors.joinToString("\n")
    return ok
  }

  var editingExam: Exam? = null
  fun load(e: Exam?) {
    editingExam = e
    paper.clear()
    e?.questions()?.forEach { paper.add(it.toString()) }
    message = ""
  }

  fun saveCustom(title: String, header: String, items: List<JSONObject>, meta: JSONObject) {
    val exam = Exam(editingExam?.id ?: UUID.randomUUID().toString(), title, JSONArray(items).toString(),
      meta.put("custom", true).put("header", header).toString(), System.currentTimeMillis(), false, 0.0,
      items.sumOf { it.optDouble("marks") })
    paper.clear()
    editingExam = null
    message = ""
    viewModelScope.launch { repo.create(exam) }
  }

  fun startLive(title: String, header: String, picked: List<Question>, minutes: Int, onReady: (String) -> Unit) =
    viewModelScope.launch {
      val id = create("", title, picked, minutes)
      repo.edit(id, false) { it.put("header", header) }
      onReady(id)
    }

  fun submit(id: String) = viewModelScope.launch { repo.submit(id) }
}

@Composable
fun ExamCenter(vm: ExamViewModel = hiltViewModel()) {
  val exams by vm.exams.collectAsState(emptyList())
  var openId by rememberSaveable { mutableStateOf("") }
  var subject by rememberSaveable { mutableStateOf("") }
  var count by rememberSaveable { mutableStateOf("10") }
  var cq by rememberSaveable { mutableStateOf("0") }
  var sq by rememberSaveable { mutableStateOf("0") }
  var minutes by rememberSaveable { mutableStateOf("10") }
  val exam = exams.firstOrNull { it.id == openId }
  val students by vm.students.collectAsState(emptyList())
  val bank by vm.questions.collectAsState(emptyList())
  var target by rememberSaveable { mutableStateOf("Myself") }
  var chapter by rememberSaveable { mutableStateOf("") }
  var level by rememberSaveable { mutableStateOf("") }
  var title by rememberSaveable { mutableStateOf("") }
  var screen by rememberSaveable { mutableStateOf("") }
  var picking by rememberSaveable { mutableStateOf(false) }
  var selected by rememberSaveable { mutableStateOf("") }
  val custom = remember { mutableStateMapOf<String, String>() }
  if (exam != null) {
    BackHandler { openId = "" }
    if (exam.submitted) Result(exam, vm) { openId = "" } else Running(exam, vm)
    return
  }
  if (screen == "custom" && exam == null) { CustomExam(vm) { screen = "" }; return }
  if (screen == "live" && exam == null) { LiveExam(vm, bank, { screen = "" }) { openId = it; screen = "" }; return }
  if (picking && exam == null) {
    BackHandler { picking = false }
    val ids = selected.split(",").filter { it.isNotEmpty() }.toSet()
    val picked = bank.filter { it.uid in ids }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
      item {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Exam title") })
        OutlinedTextField(minutes, { minutes = it }, Modifier.fillMaxWidth(), label = { Text("Minutes") })
        Text("${picked.size} selected, ${picked.sumOf { q -> custom[q.uid]?.toDoubleOrNull()?.takeIf { it > 0 && q.type != "CQ" } ?: q.marks }} marks")
        Button({ vm.startManual(target, title, picked, minutes.toIntOrNull() ?: 0, custom.toMap()) { openId = it; picking = false; selected = "" } }) { Text("Start exam") }
        TextButton({ picking = false }) { Text("Back") }
        if (vm.message.isNotEmpty()) Text(vm.message, color = MaterialTheme.colorScheme.error)
      }
      items(bank, key = { it.uid }) { q ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(q.uid in ids, { on -> selected = (if (on) ids + q.uid else ids - q.uid).joinToString(",") })
          Text("${q.type}, ${q.subject}, ${q.chapter}: ${q.text}")
        }
        if (q.uid in ids && q.type != "CQ") OutlinedTextField(custom[q.uid] ?: "${q.marks}", { custom[q.uid] = it },
          label = { Text("Marks in this exam") })
      }
    }
    return
  }
  val context = LocalContext.current
  var answerKey by rememberSaveable { mutableStateOf(false) }
  var paper by rememberSaveable { mutableStateOf("") }
  val pdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
    val e = exams.firstOrNull { it.id == paper }
    if (uri != null && e != null) vm.message = try { writeExamPdf(context, uri, e, answerKey); "PDF saved" }
      catch (error: Exception) { "Failed: ${error.message}" }
  }
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      Button({ picking = true; vm.message = "" }) { Text("Choose questions myself") }
      Button({ vm.load(null); screen = "custom" }) { Text("Custom exam (offline paper)") }
      Button({ screen = "live"; vm.message = "" }) { Text("Live exam on this phone") }
      if (vm.message.isNotEmpty()) Text(vm.message)
    }
    items(exams, key = { it.id }) { e ->
      ListItem(headlineContent = { Text(e.title) },
        supportingContent = { Text(if (JSONObject(e.answers).optBoolean("custom")) "Offline paper, ${e.total} marks" else if (!e.submitted) "In progress" else if (pending(e.questions(), JSONObject(e.answers))) "Pending evaluation" else "Score ${e.score} / ${e.total} (${if (e.total > 0) (e.score * 100 / e.total).toInt() else 0}%)") },
        trailingContent = { Row {
          TextButton({ answerKey = false; paper = e.id; pdf.launch("exam.pdf") }) { Text("PDF") }
          TextButton({ answerKey = true; paper = e.id; pdf.launch("answer-key.pdf") }) { Text("Key") }
          if (JSONObject(e.answers).optBoolean("custom")) TextButton({ vm.load(e); screen = "custom" }) { Text("Edit") }
          if (!JSONObject(e.answers).optBoolean("custom")) TextButton({ openId = e.id }) { Text(if (e.submitted) "Review" else "Resume") }
        } })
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
          TextButton({ index = i }) { Text(((if (!answered(questions[i], i, answers)) "${i + 1}" else "${i + 1} ✓") + if (answers.optBoolean("r:$i")) " ⚑" else "")) }
        }
      }
      Text("${index + 1}. ${q.optString(if (q.optString("type") == "CQ") "stimulus" else "question")}", Modifier.padding(vertical = 8.dp))
      QuestionImage(q.optString("image"))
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
      val flagged = answers.optBoolean("r:$index")
      FilterChip(flagged, { vm.review(exam.id, index, !flagged) }, { Text("⚑ Mark for review") })
    }
    items(writtenParts(q, index), key = { it.key }) { part ->
      var text by remember(exam.id, part.key) { mutableStateOf(answers.optString(part.key)) }
      OutlinedTextField(text, { text = it; vm.write(exam.id, part.key, it) }, Modifier.fillMaxWidth(),
        label = { Text("${part.prompt} [${part.max}]") }, minLines = 3)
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
    val unanswered = questions.indices.count { !answered(questions[it], it, answers) }
    AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Submit exam?") },
      text = { Text("$unanswered unanswered") },
      confirmButton = { TextButton({ confirm = false; vm.submit(exam.id) }) { Text("Submit") } },
      dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
  }
}

@Composable
private fun Result(exam: Exam, vm: ExamViewModel, onClose: () -> Unit) {
  val answers = JSONObject(exam.answers)
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      Text((if (pending(exam.questions(), answers)) "Pending evaluation: " else "Score ") + "${exam.score} / ${exam.total}", style = MaterialTheme.typography.headlineSmall)
      TextButton(onClose) { Text("Back to exams") }
    }
    itemsIndexed(exam.questions()) { i, q ->
      Column(Modifier.padding(vertical = 8.dp)) {
        Text("${i + 1}. ${q.optString(if (q.optString("type") == "CQ") "stimulus" else "question")}")
        QuestionImage(q.optString("image"))
        if (q.optString("type") == "MCQ") {
        q.optJSONArray("options").objects().filterNotNull().forEach {
          Text("${it.optString("label")}. ${it.optString("text")}")
        }
        Text("Your answer: ${chosenLabels(answers, i).joinToString().ifEmpty { "none" }}. Correct: ${correctLabels(q).joinToString()}")
        }
        writtenParts(q, i).forEach { part -> Marking(exam, part, answers, vm) }
        if (q.optString("explanation").isNotBlank()) Text(q.optString("explanation"))
        HorizontalDivider()
      }
    }
  }
}

@Composable
private fun Marking(exam: Exam, part: WrittenPart, answers: JSONObject, vm: ExamViewModel) {
  var marks by rememberSaveable(exam.id, part.key) { mutableStateOf(answers.optString("m:${part.key}")) }
  var feedback by rememberSaveable(exam.id, part.key + "f") { mutableStateOf(answers.optString("f:${part.key}")) }
  val value = marks.toDoubleOrNull()
  Text("${part.prompt} [${part.max}]", style = MaterialTheme.typography.titleSmall)
  Text("Answer: ${answers.optString(part.key).ifBlank { "none" }}")
  Text("Model answer: ${part.model}")
  OutlinedTextField(marks, { marks = it }, label = { Text("Marks given") })
  OutlinedTextField(feedback, { feedback = it }, label = { Text("Feedback") })
  val saved = answers.has("m:${part.key}") && value == answers.optDouble("m:${part.key}") && feedback == answers.optString("f:${part.key}")
  Button({ vm.mark(exam.id, part.key, value ?: 0.0, feedback) }, enabled = value != null && value >= 0 && value <= part.max && !saved) {
    Text(if (saved) "Saved" else "Save marks")
  }
}

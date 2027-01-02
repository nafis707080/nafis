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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studymate.app.data.*
import org.json.JSONObject

private val examClasses = (1..12).map { "$it" } + listOf("Admission", "Honours", "BCS")
private val combos = listOf("MCQ", "SQ", "CQ", "MCQ,CQ", "MCQ,SQ", "CQ,SQ", "MCQ,SQ,CQ")
private fun listed(cls: String) = cls.toIntOrNull()?.let { g ->
  listOf("বিজ্ঞান", "মানবিক", "ব্যবসায় শিক্ষা").flatMap { subjectsFor(g, it) }.distinct() }.orEmpty()

@Composable
private fun Input(label: String, value: String, onChange: (String) -> Unit) =
  OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })

/** An offline paper: build it, preview it, then print the PDF. */
@Composable
fun CustomExam(vm: ExamViewModel, close: () -> Unit) {
  val old = vm.editingExam?.let { JSONObject(it.answers) }
  var cls by rememberSaveable { mutableStateOf(old?.optString("cls").orEmpty()) }
  var subject by rememberSaveable { mutableStateOf(old?.optString("subject").orEmpty()) }
  var chapter by rememberSaveable { mutableStateOf(old?.optString("chapter").orEmpty()) }
  var chapterTitle by rememberSaveable { mutableStateOf(old?.optString("chapterTitle").orEmpty()) }
  var title by rememberSaveable { mutableStateOf(vm.editingExam?.title.orEmpty()) }
  var types by rememberSaveable { mutableStateOf(old?.optString("types").orEmpty().ifEmpty { "MCQ" }) }
  var json by rememberSaveable { mutableStateOf("") }
  val marks = remember { mutableStateMapOf("MCQ" to "1", "SQ" to "2", "CQ" to "10") }
  LaunchedEffect(Unit) {
    vm.paper.map { JSONObject(it) }.forEach { marks[it.optString("type")] = "${it.optDouble("marks")}" }
  }
  val times = remember { mutableStateMapOf<String, String>() }
  var overall by rememberSaveable { mutableStateOf("") }
  val d = vm.draft
  if (d != null) {
    QuestionEditor(d, vm.message, false, { vm.draft = it; vm.message = "" }) { vm.addDraft() }
    return
  }
  BackHandler { close() }
  val chosen = types.split(",")
  val questions = vm.paper.map { JSONObject(it) }.filter { it.optString("type") in chosen }
  val total = questions.sumOf { marks[it.optString("type")]?.toDoubleOrNull() ?: it.optDouble("marks") }
  val duration = overall.toIntOrNull() ?: chosen.sumOf { times[it]?.toIntOrNull() ?: 0 }
  val ready = listOf(cls, subject, chapter).all { it.isNotBlank() }
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      TextButton(close) { Text("‹ Back") }
      Input("Exam title", title) { title = it }
      Choice("Class", examClasses, cls) { cls = it; subject = "" }
      Choice("Subject", listed(cls), subject) { subject = it }
      if (cls.toIntOrNull() == null) Input("Custom subject", subject) { subject = it }
      Choice("Chapter", (1..25).map { "$it" }, chapter) { chapter = it }
      Input("Chapter title", chapterTitle) { chapterTitle = it }
      Choice("Exam type", combos, types) { types = it.ifEmpty { "MCQ" } }
      chosen.forEach { t ->
        Row {
          OutlinedTextField(marks[t].orEmpty(), { marks[t] = it }, Modifier.weight(1f), label = { Text("Marks per $t") })
          OutlinedTextField(times[t].orEmpty(), { times[t] = it }, Modifier.weight(1f), label = { Text("$t minutes") })
        }
      }
      Input("Overall minutes (empty = sum)", overall) { overall = it }
      Text(chosen.joinToString { t -> "$t: ${questions.count { it.optString("type") == t }}" })
      Text("${questions.size} questions, $total marks, $duration minutes")
      Row {
        chosen.forEach { t ->
          TextButton({ vm.message = ""; vm.draft = draftOf(null).copy(type = t, cls = cls, subject = subject, chapter = chapter) },
            enabled = ready) { Text("＋ $t") }
        }
      }
      OutlinedTextField(json, { json = it }, Modifier.fillMaxWidth(), label = { Text("Paste question JSON") }, maxLines = 6)
      TextButton({ if (vm.addJson(json, cls, subject, chapter)) json = "" }, enabled = ready && json.isNotBlank()) { Text("Import JSON") }
      if (vm.message.isNotEmpty()) Text(vm.message)
      Text("Preview", style = MaterialTheme.typography.titleMedium)
    }
    itemsIndexed(questions) { i, q ->
      Text("${i + 1}. ${q.optString(if (q.optString("type") == "CQ") "stimulus" else "question")} [${marks[q.optString("type")]}]")
      q.optJSONArray("options").objects().filterNotNull().forEach { Text("   ${it.optString("label")}. ${it.optString("text")}") }
      q.optJSONArray("subparts").objects().filterNotNull().forEach { Text("   ${it.optString("label")}) ${it.optString("question")}") }
      TextButton({ vm.paper.removeAll { JSONObject(it).toString() == q.toString() } }) { Text("Remove") }
    }
    item {
      Button({
        val header = "Class $cls, $subject, chapter $chapter $chapterTitle\nDuration: $duration minutes (" +
          chosen.joinToString { "$it ${times[it].orEmpty().ifEmpty { "-" }}" } + ")"
        vm.saveCustom(title, header, questions.map { applyMarks(it, marks[it.optString("type")]?.toDoubleOrNull()) },
          JSONObject().put("cls", cls).put("subject", subject).put("chapter", chapter).put("chapterTitle", chapterTitle).put("types", types))
        close()
      }, enabled = ready && title.isNotBlank() && questions.isNotEmpty()) { Text("Save exam") }
    }
  }
}

/** A timed exam on this phone, drawn at random from the Question Bank. */
@Composable
fun LiveExam(vm: ExamViewModel, bank: List<Question>, close: () -> Unit, started: (String) -> Unit) {
  var cls by rememberSaveable { mutableStateOf("") }
  var subject by rememberSaveable { mutableStateOf("") }
  var title by rememberSaveable { mutableStateOf("") }
  var types by rememberSaveable { mutableStateOf("MCQ") }
  var minutes by rememberSaveable { mutableStateOf("30") }
  var chapters by remember { mutableStateOf(setOf<String>()) }
  val counts = remember { mutableStateMapOf<String, String>() }
  val marks = remember { mutableStateMapOf<String, String>() }
  BackHandler { close() }
  val inClass = bank.filter { it.className.removePrefix("Class ") == cls }
  val inSubject = inClass.filter { it.subject == subject }
  val pool = inSubject.filter { it.chapter in chapters &&
    (it.type != "MCQ" || correctLabels(JSONObject(it.json)).isNotEmpty()) }
  val chosen = types.split(",")
  val wanted = chosen.associateWith { counts[it]?.toIntOrNull() ?: 0 }
  val enough = wanted.all { (t, n) -> n > 0 && pool.count { it.type == t } >= n }
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      TextButton(close) { Text("‹ Back") }
      Input("Exam title", title) { title = it }
      Choice("Class", bank.map { it.className.removePrefix("Class ") }, cls) { cls = it; subject = ""; chapters = emptySet() }
      Choice("Subject", inClass.map { it.subject }, subject) { subject = it; chapters = emptySet() }
      Text("Chapters")
      LazyRow {
        items(inSubject.map { it.chapter }.distinct().sortedBy { it.toIntOrNull() ?: 99 }) { c ->
          FilterChip(c in chapters, { chapters = if (c in chapters) chapters - c else chapters + c }, { Text(c) }, Modifier.padding(end = 4.dp))
        }
      }
      Choice("Exam type", combos, types) { types = it.ifEmpty { "MCQ" } }
      chosen.forEach { t ->
        val available = pool.count { it.type == t }
        Text("$t available: $available", color = if ((wanted[t] ?: 0) > available) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        Row {
          OutlinedTextField(counts[t].orEmpty(), { counts[t] = it }, Modifier.weight(1f), label = { Text("How many") })
          OutlinedTextField(marks[t].orEmpty(), { marks[t] = it }, Modifier.weight(1f), label = { Text("Marks each") })
        }
      }
      Input("Minutes", minutes) { minutes = it }
      if (!enough) Text("Choose chapters and a count for each type, within what is available.")
      Button({
        val picked = wanted.flatMap { (t, n) -> pool.filter { it.type == t }.shuffled().take(n) }.map { q ->
          val changed = applyMarks(JSONObject(q.json), marks[q.type]?.toDoubleOrNull())
          q.copy(marks = changed.optDouble("marks"), json = changed.toString())
        }
        val header = "Class $cls, $subject, chapter ${chapters.joinToString()}\nDuration: $minutes minutes"
        vm.startLive(title.ifBlank { "$subject live exam" }, header, picked, minutes.toIntOrNull() ?: 0, started)
      }, enabled = enough && (minutes.toIntOrNull() ?: 0) > 0) { Text("Start live exam") }
    }
  }
}

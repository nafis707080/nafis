package com.studymate.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studymate.app.data.*
import org.json.JSONArray
import org.json.JSONObject

data class Opt(val label: String, val text: String, val correct: Boolean)
data class Part(val question: String, val marks: String, val answer: String)
data class Draft(val original: Question?, val type: String, val cls: String, val subject: String, val chapter: String,
  val difficulty: String, val text: String, val marks: String, val negative: String, val explanation: String,
  val answer: String, val options: List<Opt>, val parts: List<Part>,
  val tags: String = "", val image: String = "",
  val ownBoard: String = "", val ownYear: String = "")

private val partLabels = listOf("ক", "খ", "গ", "ঘ")

fun draftOf(old: Question?): Draft {
  val q = JSONObject(old?.json ?: "{}")
  val options = q.optJSONArray("options").objects().filterNotNull()
    .map { Opt(it.optString("label"), it.optString("text"), it.optBoolean("is_correct")) }
  val parts = q.optJSONArray("subparts").objects().filterNotNull()
    .map { Part(it.optString("question"), it.optString("marks"), it.optString("model_answer")) }
  return Draft(old, q.optString("type", "MCQ"), q.optString("class"), q.optString("subject"), q.optString("chapter"),
    q.optString("difficulty", "MEDIUM"), q.optString(if (old?.type == "CQ") "stimulus" else "question"),
    q.optString("marks", "1"), q.optString("negative_marks", "0"), q.optString("explanation"), q.optString("model_answer"),
    options.ifEmpty { listOf(Opt("A", "", false), Opt("B", "", false)) },
    parts.ifEmpty { listOf("1", "2", "3", "4").map { Part("", it, "") } },
    q.optJSONArray("tags")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } } ?: "", q.optString("image"),
    q.optString("ownBoard"), q.optString("ownYear"))
}

/** Starts from the original JSON so that source, id and other fields survive an edit. */
fun Draft.validated(): ParseResult {
  val q = JSONObject(original?.json ?: "{}")
  q.put("type", type).put("class", cls).put("subject", subject).put("chapter", chapter).put("difficulty", difficulty)
    .put("explanation", explanation).put(if (type == "CQ") "stimulus" else "question", text)
    .put("marks", marks.toDoubleOrNull() ?: 0.0)
  if (type == "MCQ") {
    val multiple = options.count { it.correct } > 1 || q.optString("answer_mode") == "MULTIPLE"
    q.put("negative_marks", negative.toDoubleOrNull() ?: -1.0).put("answer_mode", if (multiple) "MULTIPLE" else "SINGLE")
      .put("options", JSONArray(options.map { JSONObject().put("label", it.label).put("text", it.text).put("is_correct", it.correct) }))
  }
  q.put("tags", JSONArray(tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }))
  if (image.isEmpty()) q.remove("image") else q.put("image", image)
  if (type != "MCQ") q.put("model_answer", answer)
  if (ownBoard.isBlank()) q.remove("ownBoard") else q.put("ownBoard", ownBoard.trim())
  if (ownYear.toIntOrNull() == null) q.remove("ownYear") else q.put("ownYear", ownYear.toInt())
  if (type == "CQ" && parts.all { it.question.isBlank() }) q.remove("subparts")
  else if (type == "CQ") q.put("subparts", JSONArray(parts.mapIndexed { i, p -> JSONObject().put("label", partLabels[i])
    .put("question", p.question).put("marks", p.marks.toDoubleOrNull() ?: 0.0).put("model_answer", p.answer) }))
  return parseQuestions(JSONObject().put("schema_version", "1.0").put("questions", JSONArray().put(q)).toString())
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) =
  OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })

@Composable
fun QuestionEditor(d: Draft, message: String, busy: Boolean, onChange: (Draft?) -> Unit, onSave: () -> Unit) {
  BackHandler { onChange(null) }
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    item {
      if (d.original == null) Row {
        listOf("MCQ", "SQ", "CQ").forEach { FilterChip(d.type == it, { onChange(d.copy(type = it)) }, { Text(it) }, Modifier.padding(end = 8.dp)) }
      }
      Row {
        listOf("EASY", "MEDIUM", "HARD").forEach { FilterChip(d.difficulty == it, { onChange(d.copy(difficulty = it)) }, { Text(it) }, Modifier.padding(end = 8.dp)) }
      }
      Field("Class", d.cls) { onChange(d.copy(cls = it)) }
      Field("Subject", d.subject) { onChange(d.copy(subject = it)) }
      Field("Chapter", d.chapter) { onChange(d.copy(chapter = it)) }
      Field(if (d.type == "CQ") "Stimulus" else "Question", d.text) { onChange(d.copy(text = it)) }
      Field(if (d.type == "CQ") "Marks (if there are no subparts)" else "Marks", d.marks) { onChange(d.copy(marks = it)) }
      if (d.type == "MCQ") Field("Negative marks", d.negative) { onChange(d.copy(negative = it)) }
      if (d.type != "MCQ") Field("Model answer", d.answer) { onChange(d.copy(answer = it)) }
    }
    if (d.type == "MCQ") itemsIndexed(d.options) { i, o ->
      fun set(n: Opt) = onChange(d.copy(options = d.options.mapIndexed { j, x -> if (i == j) n else x }))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(o.correct, { set(o.copy(correct = it)) })
        OutlinedTextField(o.text, { set(o.copy(text = it)) }, Modifier.weight(1f), label = { Text("Option ${o.label}") })
        if (d.options.size > 2) TextButton({ onChange(d.copy(options = d.options.filterIndexed { j, _ -> j != i })) }) { Text("✕") }
      }
    }
    if (d.type == "CQ") itemsIndexed(d.parts) { i, p ->
      fun set(n: Part) = onChange(d.copy(parts = d.parts.mapIndexed { j, x -> if (i == j) n else x }))
      Column {
        Field("${partLabels[i]} question", p.question) { set(p.copy(question = it)) }
        Field("${partLabels[i]} marks", p.marks) { set(p.copy(marks = it)) }
        Field("${partLabels[i]} model answer", p.answer) { set(p.copy(answer = it)) }
      }
    }
    item {
      if (d.type == "MCQ") TextButton({
        val label = ('A'..'Z').map { it.toString() }.firstOrNull { l -> d.options.none { it.label == l } }
        if (label != null) onChange(d.copy(options = d.options + Opt(label, "", false)))
      }) { Text("Add option") }
      Field("Explanation", d.explanation) { onChange(d.copy(explanation = it)) }
      Field("Tags (comma separated)", d.tags) { onChange(d.copy(tags = it)) }
      Field("Board for this question only", d.ownBoard) { onChange(d.copy(ownBoard = it)) }
      Field("Year for this question only", d.ownYear) { onChange(d.copy(ownYear = it)) }
      ImagePicker(d.image) { onChange(d.copy(image = it)) }
      if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
      Row {
        Button(onSave, enabled = !busy) { Text("Save question") }
        TextButton({ onChange(null) }) { Text("Cancel") }
      }
    }
  }
}

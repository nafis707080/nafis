package com.studymate.app.ui

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch
import org.json.JSONObject

data class SetInfo(val id: String, val title: String, val cls: String, val subject: String, val chapter: String,
  val board: String, val year: String, val types: String)

private val classes = (1..12).map { "$it" } + listOf("Admission", "Honours", "BCS")
private val typeSets = listOf("MCQ", "CQ", "SQ", "MCQ,CQ", "MCQ,SQ", "CQ,SQ", "MCQ,CQ,SQ")

/** Older questions have no set yet, so they are grouped by their details. */
private fun infoOf(q: Question): SetInfo {
  val j = JSONObject(q.json)
  val id = j.optString("set").ifEmpty { "old|${q.className}|${q.subject}|${q.chapter}|${q.board}|${q.year}" }
  return SetInfo(id, j.optString("setTitle").ifEmpty { "${q.subject}, chapter ${q.chapter} ${q.board}".trim() },
    q.className, q.subject, q.chapter, j.optString("setBoard", q.board), j.optString("setYear", if (q.year > 0) "${q.year}" else ""),
    j.optString("setTypes").ifEmpty { q.type })
}

/** Writes the set details into a question. A question's own board or year wins. */
private fun stamp(j: JSONObject, s: SetInfo): JSONObject {
  val board = j.optString("ownBoard").ifEmpty { s.board }
  val year = j.optInt("ownYear", s.year.toIntOrNull() ?: 0)
  return j.put("set", s.id).put("setTitle", s.title).put("setTypes", s.types).put("setBoard", s.board).put("setYear", s.year)
    .put("class", s.cls).put("subject", s.subject).put("chapter", s.chapter)
    .put("source", JSONObject().put("type", "CUSTOM").put("board", board).put("year", year))
}

private fun Question.with(j: JSONObject) = copy(className = j.optString("class"), subject = j.optString("subject"),
  chapter = j.optString("chapter"), board = j.getJSONObject("source").optString("board"),
  year = j.getJSONObject("source").optInt("year"), json = j.toString())

@HiltViewModel
class QuestionViewModel @Inject constructor(private val repo: QuestionRepository, private val db: StudyDatabase) : ViewModel() {
  val questions = repo.questions
  var message by mutableStateOf("")
  var draft by mutableStateOf<Draft?>(null)
  var open by mutableStateOf<SetInfo?>(null)
  var busy by mutableStateOf(false)

  private fun task(done: String, block: suspend () -> Unit) = viewModelScope.launch {
    busy = true
    message = try { block(); done } catch (e: Exception) { "Failed: ${e.message}" }
    busy = false
  }

  fun saveDraft(set: SetInfo, order: Int) {
    val d = draft ?: return
    if (busy) return
    val result = d.validated()
    val parsed = result.valid.firstOrNull()
    if (parsed == null) { message = result.errors.joinToString(); return }
    if (!parsed.json.has("order")) parsed.json.put("order", order)
    stamp(parsed.json, set)
    task("Question saved") { repo.save(parsed, d.original); draft = null }
  }

  fun import(set: SetInfo, result: ParseResult, start: Int) {
    if (busy) return
    val items = result.valid.mapIndexed { i, p -> p.also { stamp(it.json.put("order", start + i), set) } }
    task("Imported ${items.size} questions") { repo.import("pasted JSON", ParseResult(items, emptyList(), items.size), false); open = set }
  }

  fun editSet(items: List<Question>, set: SetInfo) = task("Set details saved") {
    items.forEach { db.questions().update(it.with(stamp(JSONObject(it.json), set))) }
    open = set
  }

  fun move(items: List<Question>, from: Int, to: Int) = task("") {
    val list = items.toMutableList()
    list.add(to, list.removeAt(from))
    list.forEachIndexed { i, q -> db.questions().update(q.copy(json = JSONObject(q.json).put("order", i).toString())) }
  }

  fun favourite(q: Question) = task("") { repo.toggleFavourite(q) }

  fun delete(items: List<Question>) = task("Deleted") { items.forEach { repo.delete(it) } }
}

@Composable
private fun SetForm(initial: SetInfo, used: List<String>, confirm: String, onDone: (SetInfo) -> Unit, onCancel: () -> Unit) {
  var s by remember(initial.id) { mutableStateOf(initial) }
  val listed = s.cls.toIntOrNull()?.let { g -> listOf("বিজ্ঞান", "মানবিক", "ব্যবসায় শিক্ষা").flatMap { subjectsFor(g, it) }.distinct() }
  Column {
    OutlinedTextField(s.title, { s = s.copy(title = it) }, label = { Text("Set title") })
    Choice("Class", classes, s.cls) { s = s.copy(cls = it, subject = "") }
    Choice("Subject", listed ?: used, s.subject) { s = s.copy(subject = it) }
    if (listed == null) OutlinedTextField(s.subject, { s = s.copy(subject = it) }, label = { Text("Custom subject") })
    Choice("Chapter", (1..25).map { "%02d".format(it) }, s.chapter.padStart(2, '0').takeIf { s.chapter.isNotEmpty() } ?: "") {
      s = s.copy(chapter = it.trimStart('0')) }
    Choice("Board", listOf("Dhaka", "Rajshahi", "Chattogram", "Cumilla", "Jashore", "Barishal", "Sylhet", "Dinajpur", "Mymensingh", "Madrasah"), s.board) { s = s.copy(board = it) }
    OutlinedTextField(s.board, { s = s.copy(board = it) }, label = { Text("Board (or type your own)") })
    OutlinedTextField(s.year, { s = s.copy(year = it.filter(Char::isDigit).take(4)) }, label = { Text("Year") })
    Choice("Types", typeSets, s.types) { s = s.copy(types = it) }
    Row {
      Button({ onDone(s) }, enabled = listOf(s.title, s.cls, s.subject, s.chapter, s.types).all { it.isNotBlank() }) { Text(confirm) }
      TextButton(onCancel) { Text("Cancel") }
    }
  }
}

/** One question as lines of text; answers are added only for the guide. */
private fun lines(q: Question, number: Int, guide: Boolean): String {
  val j = JSONObject(q.json)
  val out = mutableListOf("$number. ${q.text}")
  j.optJSONArray("options").objects().filterNotNull().forEach { out += "    ${it.optString("label")}. ${it.optString("text")}" }
  val parts = j.optJSONArray("subparts").objects().filterNotNull()
  parts.forEach {
    out += "    ${it.optString("label")}) ${it.optString("question")}"
    if (guide) out += "      Answer: ${it.optString("model_answer").ifBlank { "not provided" }}"
  }
  if (guide && parts.isEmpty()) {
    val answer = if (q.type == "MCQ") correctLabels(j).joinToString() else j.optString("model_answer")
    out += "    Answer: ${answer.ifBlank { "not provided" }}"
  }
  if (guide && j.optString("explanation").isNotBlank()) out += "    Explanation: ${j.optString("explanation")}"
  return out.joinToString("\n")
}

fun writeSetPdf(context: Context, uri: Uri, heading: String, blocks: List<String>) {
  val paint = TextPaint().apply { textSize = 12f; isAntiAlias = true }
  fun layout(text: String) = StaticLayout.Builder.obtain(text, 0, text.length, paint, 515).build()
  val document = PdfDocument()
  try {
    var number = 0
    var page: PdfDocument.Page? = null
    var y = 0f
    fun newPage() {
      page?.let { document.finishPage(it) }
      val next = document.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
      next.canvas.drawText("Page $number", 270f, 820f, paint)
      page = next
      y = 40f
    }
    newPage()
    (listOf(heading) + blocks).forEach { block ->
      val height = layout(block).height
      if (y + height > 800f && height <= 760 && y > 40f) newPage()
      block.split("\n").forEach { line ->
        val text = layout(line)
        if (y + text.height > 800f) newPage()
        val canvas = page!!.canvas
        canvas.save()
        canvas.translate(40f, y)
        text.draw(canvas)
        canvas.restore()
        y += text.height + 3f
      }
      y += 10f
    }
    document.finishPage(page!!)
    context.contentResolver.openOutputStream(uri, "wt")!!.use { document.writeTo(it) }
  } finally { document.close() }
}

@Composable
fun QuestionBank(vm: QuestionViewModel = hiltViewModel()) {
  val all by vm.questions.collectAsState(emptyList())
  val grouped = all.groupBy { infoOf(it).id }
  val sets = grouped.values.map { infoOf(it.first()) }
  val used = sets.map { it.subject }.distinct()
  var adding by remember { mutableStateOf(false) }
  var purpose by rememberSaveable { mutableStateOf("") }
  var mode by rememberSaveable { mutableStateOf("Practice") }
  var cls by rememberSaveable { mutableStateOf("") }
  var subject by rememberSaveable { mutableStateOf("") }
  var chapter by rememberSaveable { mutableStateOf("") }
  var board by rememberSaveable { mutableStateOf("") }
  var year by rememberSaveable { mutableStateOf("") }
  var editDetails by remember { mutableStateOf(false) }
  var json by remember { mutableStateOf("") }
  var preview by remember { mutableStateOf<ParseResult?>(null) }
  var deleting by remember { mutableStateOf<List<Question>?>(null) }
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
  val context = LocalContext.current
  val set = vm.open
  val inSet = set?.let { s -> grouped[s.id].orEmpty().sortedWith(compareBy({ JSONObject(it.json).optInt("order") }, { it.createdAt })) }.orEmpty()
  val pdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
    if (uri != null && set != null) vm.message = try {
      writeSetPdf(context, uri, "${set.title}\nClass ${set.cls}, ${set.subject}, chapter ${set.chapter}",
        inSet.mapIndexed { i, q -> lines(q, i + 1, mode == "Guide") })
      "PDF saved"
    } catch (e: Exception) { "Failed: ${e.message}" }
  }

  val d = vm.draft
  if (d != null && set != null) {
    QuestionEditor(d, vm.message, vm.busy, { vm.draft = it; if (it == null) vm.message = "" }) { vm.saveDraft(set, inSet.size) }
    return
  }

  if (adding) {
    BackHandler { adding = false }
    LazyColumn(Modifier.fillMaxSize()) {
      item { Column(pad) { SetForm(SetInfo(remember { UUID.randomUUID().toString() }, "", "", "", "", "", "", "MCQ"), used, "Continue",
        { vm.open = it; vm.message = ""; mode = "Edit"; adding = false }) { adding = false } } }
    }
    return
  }

  if (set == null) {
    val shown = sets.filter { (cls.isEmpty() || it.cls == cls) && (subject.isEmpty() || it.subject == subject) &&
      (chapter.isEmpty() || it.chapter == chapter) && (board.isEmpty() || it.board == board) && (year.isEmpty() || it.year == year) }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Column(pad) {
          Button({ adding = true }, Modifier.fillMaxWidth()) { Text("＋ Add Questions") }
          Button({ purpose = "view" }, Modifier.fillMaxWidth()) { Text("Question View Modes") }
          Button({ purpose = "pdf" }, Modifier.fillMaxWidth()) { Text("Question to PDF") }
          if (purpose.isNotEmpty()) Text(if (purpose == "pdf") "Tap a set to preview and download its PDF." else "Tap a set to choose a view mode.")
          LazyRow {
            item {
              Choice("Class", sets.map { it.cls }, cls) { cls = it }
              Choice("Subject", used, subject) { subject = it }
              Choice("Chapter", sets.map { it.chapter }, chapter) { chapter = it }
              Choice("Board", sets.map { it.board }, board) { board = it }
              Choice("Year", sets.map { it.year }, year) { year = it }
              TextButton({ cls = ""; subject = ""; chapter = ""; board = ""; year = "" }) { Text("Reset") }
            }
          }
          if (shown.isEmpty()) Text("No question sets found.")
        }
      }
      items(shown, key = { it.id }) { s ->
        Card({ vm.open = s; vm.message = ""; mode = "Practice" }, pad) {
          Column(Modifier.padding(12.dp)) {
            Text(s.title, style = MaterialTheme.typography.titleMedium)
            Text("Class ${s.cls}")
          }
        }
      }
    }
    return
  }

  BackHandler { vm.open = null; vm.message = ""; preview = null; json = ""; editDetails = false }
  LazyColumn(Modifier.fillMaxSize()) {
    item {
      Column(pad) {
        Text(set.title, style = MaterialTheme.typography.titleLarge)
        Row {
          listOf("Practice", "Guide", "Edit").forEach { m -> FilterChip(mode == m, { mode = m }, { Text(m) }, Modifier.padding(end = 8.dp)) }
        }
        if (vm.message.isNotEmpty()) Text(vm.message)
        if (mode != "Edit") Button({ pdf.launch("${set.title}-$mode.pdf") }, enabled = inSet.isNotEmpty()) { Text("Download $mode PDF") }
        else {
          TextButton({ editDetails = !editDetails }) { Text("✎ Edit set details") }
          if (editDetails) SetForm(set, used, "Save details", { vm.editSet(inSet, it); editDetails = false }) { editDetails = false }
          Row {
            set.types.split(",").forEach { type ->
              TextButton({
                vm.message = ""
                vm.draft = draftOf(null).copy(type = type, cls = set.cls, subject = set.subject, chapter = set.chapter)
              }) { Text("＋ $type") }
            }
          }
          OutlinedTextField(json, { json = it; preview = null }, Modifier.fillMaxWidth(), label = { Text("Paste question JSON") }, maxLines = 8)
          TextButton({ preview = parseSet(json) }, enabled = json.isNotBlank()) { Text("Check and preview") }
          preview?.let { p ->
            Text("${p.valid.size} valid, ${p.errors.size} errors")
            p.errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
            p.valid.forEach {
              val has = it.type == "MCQ" && correctLabels(it.json).isNotEmpty() || it.json.optString("model_answer").isNotBlank() ||
                it.json.optJSONArray("subparts").objects().any { s -> !s?.optString("model_answer").isNullOrBlank() }
              Text("${it.type}: ${it.text} (${if (has) "answer given" else "no answer"})")
            }
            Row {
              Button({ vm.import(set, p, inSet.size); json = ""; preview = null }, enabled = p.errors.isEmpty() && p.valid.isNotEmpty()) { Text("Import all") }
              TextButton({ preview = null }) { Text("Cancel") }
            }
          }
          if (inSet.isNotEmpty()) TextButton({ deleting = inSet }) { Text("Delete this set", color = MaterialTheme.colorScheme.error) }
        }
      }
    }
    itemsIndexed(inSet, key = { _, q -> q.uid }) { i, q ->
      Column(pad) {
        QuestionImage(JSONObject(q.json).optString("image"))
        Text(lines(q, i + 1, mode != "Practice"))
        if (mode == "Edit") Row {
          TextButton({ vm.message = ""; vm.draft = draftOf(q) }) { Text("Edit") }
          TextButton({ vm.move(inSet, i, i - 1) }, enabled = i > 0 && !vm.busy) { Text("↑") }
          TextButton({ vm.move(inSet, i, i + 1) }, enabled = i < inSet.lastIndex && !vm.busy) { Text("↓") }
          TextButton({ vm.favourite(q) }) { Text(if (q.favourite) "★" else "☆") }
          TextButton({ deleting = listOf(q) }) { Text("Delete") }
        }
        HorizontalDivider()
      }
    }
  }
  deleting?.let { list ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${list.size} question(s)?") },
      confirmButton = { TextButton({ vm.delete(list); if (list.size == inSet.size) vm.open = null; deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
}

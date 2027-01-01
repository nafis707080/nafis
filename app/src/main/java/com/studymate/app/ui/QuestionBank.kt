package com.studymate.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Preview(val name: String, val size: Long, val result: ParseResult, val duplicates: Set<Int>)

@HiltViewModel
class QuestionViewModel @Inject constructor(private val repo: QuestionRepository,
  @ApplicationContext private val context: android.content.Context) : ViewModel() {
  val questions = repo.questions
  val history = repo.history
  var preview by mutableStateOf<Preview?>(null)
  var message by mutableStateOf("")
  var busy by mutableStateOf(false)

  private fun task(block: suspend () -> Unit) = viewModelScope.launch {
    busy = true
    try { block() } catch (e: Exception) { message = "Failed: ${e.message}" } finally { busy = false }
  }

  fun open(uri: Uri) = task {
    preview = withContext(Dispatchers.IO) {
      var name = "questions.json"
      var size = 0L
      context.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) {
          name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
          size = it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE))
        }
      }
      require(size <= 5_000_000) { "File is larger than 5 MB. Split it into smaller files." }
      val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
      val result = parseQuestions(text)
      Preview(name, size, result, repo.duplicates(result.valid))
    }
    message = ""
  }

  fun import(skip: Boolean, keep: Set<Int> = emptySet()) {
    val p = preview ?: return
    if (busy) return
    task {
      val r = repo.import(p.name, p.result, skip, keep)
      message = "Imported ${r.imported}, skipped ${r.skipped}, failed ${r.failed}"
      preview = null
    }
  }

  fun save(uri: Uri, items: List<Question>?) = task {
    withContext(Dispatchers.IO) {
      val text = if (items == null) context.assets.open("template.json").bufferedReader().use { it.readText() } else repo.export(items)
      context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(text) }
    }
    message = "File saved"
  }

  var draft by mutableStateOf<Draft?>(null)

  fun saveDraft() {
    val d = draft ?: return
    if (busy) return
    val result = d.validated()
    val parsed = result.valid.firstOrNull()
    if (parsed == null) message = result.errors.joinToString()
    else task { repo.save(parsed, d.original); draft = null; message = "Question saved" }
  }

  fun favourite(q: Question) = task { repo.toggleFavourite(q) }

  fun delete(q: Question) = task { repo.delete(q) }
}

@Composable
fun QuestionBank(vm: QuestionViewModel = hiltViewModel()) {
  val all by vm.questions.collectAsState(emptyList())
  val history by vm.history.collectAsState(emptyList())
  var search by remember { mutableStateOf("") }
  var showHistory by remember { mutableStateOf(false) }
  var open by remember { mutableStateOf("") }
  var deleting by remember { mutableStateOf<Question?>(null) }
  val words = search.trim().split(" ")
  var filter by remember { mutableStateOf("All") }
  var cls by remember { mutableStateOf("") }
  var subject by remember { mutableStateOf("") }
  var chapter by remember { mutableStateOf("") }
  var board by remember { mutableStateOf("") }
  var year by remember { mutableStateOf("") }
  val shown = all.filter { q ->
    val haystack = "${q.text} ${q.type} class${q.className} ${q.subject} ${q.chapter} ${q.board} ${q.year} ${q.difficulty} ${org.json.JSONObject(q.json).optString("tags")}"
    words.all { haystack.contains(it, ignoreCase = true) } &&
      (filter == "All" || filter == q.type || filter == q.difficulty || filter == "★" && q.favourite) &&
      (cls.isEmpty() || q.className == cls) && (subject.isEmpty() || q.subject == subject) &&
      (chapter.isEmpty() || q.chapter == chapter) && (board.isEmpty() || q.board == board) && (year.isEmpty() || q.year.toString() == year)
  }
  val pick = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::open) }
  val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { it?.let { uri -> vm.save(uri, shown) } }
  val template = rememberLauncherForActivityResult(CreateDocument("application/json")) { it?.let { uri -> vm.save(uri, null) } }
  val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)

  if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
  val draft = vm.draft
  if (draft != null) {
    QuestionEditor(draft, vm.message, vm.busy, { vm.draft = it; if (it == null) vm.message = "" }, vm::saveDraft)
    return
  }
  val p = vm.preview
  if (p != null) {
    var keep by remember(p) { mutableStateOf(setOf<Int>()) }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        val counts = p.result.valid.groupingBy { it.type }.eachCount()
        Column(pad) {
          Text("${p.name} (${p.size / 1024} KB)", style = MaterialTheme.typography.titleMedium)
          Text("Detected: ${p.result.total}   Valid: ${p.result.valid.size}")
          Text("MCQ ${counts["MCQ"] ?: 0}   CQ ${counts["CQ"] ?: 0}   SQ ${counts["SQ"] ?: 0}")
          Text("Already imported or repeated IDs: ${p.duplicates.size}")
          val ready = !vm.busy && p.result.valid.isNotEmpty()
          if (p.duplicates.isNotEmpty()) {
            Button({ vm.import(true, keep) }, enabled = ready) { Text("Import, skipping unticked duplicates") }
            OutlinedButton({ vm.import(false) }, enabled = ready) { Text("Import all as new") }
          } else Button({ vm.import(true) }, enabled = ready) { Text("Import ${p.result.valid.size} valid questions") }
          TextButton({ vm.preview = null }) { Text("Cancel") }
        }
      }
      items(p.duplicates.toList()) { n ->
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
          Checkbox(n in keep, { on -> keep = if (on) keep + n else keep - n })
          Text("Duplicate: ${p.result.valid[n].text}")
        }
      }
      items(p.result.errors) { Text(it, pad, color = MaterialTheme.colorScheme.error) }
      items(p.result.valid) { Text("${it.type}: ${it.text}", pad) }
    }
    return
  }
  LazyColumn(Modifier.fillMaxSize()) {
    item {
      Column(pad) {
        Row {
          Button({ pick.launch(arrayOf("*/*")) }) { Text("Import") }
          TextButton({ export.launch("questions.json") }, enabled = shown.isNotEmpty()) { Text("Export ${shown.size}") }
          TextButton({ template.launch("template.json") }) { Text("Template") }
        }
        Button({ vm.message = ""; vm.draft = draftOf(null) }) { Text("Add question") }
        TextButton({ showHistory = !showHistory }) { Text(if (showHistory) "Show questions" else "Import history") }
        if (vm.message.isNotEmpty()) Text(vm.message)
        LazyRow {
          item {
            Choice("Class", all.map { it.className }, cls) { cls = it }
            Choice("Subject", all.map { it.subject }, subject) { subject = it }
            Choice("Chapter", all.map { it.chapter }, chapter) { chapter = it }
            Choice("Board", all.map { it.board }, board) { board = it }
            Choice("Year", all.map { it.year.toString() }, year) { year = it }
          }
        }
        LazyRow {
          items(listOf("All", "★", "MCQ", "CQ", "SQ", "EASY", "MEDIUM", "HARD")) { f ->
            FilterChip(filter == f, { filter = f }, { Text(f) }, Modifier.padding(end = 4.dp))
          }
        }
        if (!showHistory) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search text, subject, chapter, board, year") })
      }
    }
    if (showHistory) items(history) {
      ListItem(headlineContent = { Text(it.fileName) }, supportingContent = {
        Text("${java.text.DateFormat.getDateTimeInstance().format(it.date)}\nTotal ${it.total}, imported ${it.imported}, skipped ${it.skipped}, failed ${it.failed}") })
    } else if (shown.isEmpty()) item { Text("No questions found. Import a JSON file.", pad) }
    else items(shown, key = { it.uid }) { q ->
      Column(Modifier.fillMaxWidth().clickable { open = if (open == q.uid) "" else q.uid }) {
        ListItem(headlineContent = { Text(q.text) },
          supportingContent = { Text("${q.type}, ${q.subject}, ${q.chapter}, ${q.marks} marks") })
        if (open == q.uid) Column(pad) {
          QuestionImage(org.json.JSONObject(q.json).optString("image"))
          Text(details(q.json))
          TextButton({ vm.message = ""; vm.draft = draftOf(q) }) { Text("Edit") }
          TextButton({ vm.favourite(q) }) { Text(if (q.favourite) "★ Remove favourite" else "☆ Favourite") }
          TextButton({ deleting = q }) { Text("Delete") }
        }
        HorizontalDivider()
      }
    }
  }
  deleting?.let { q ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this question?") },
      confirmButton = { TextButton({ vm.delete(q); deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
}

private fun details(json: String): String {
  val q = org.json.JSONObject(json)
  val lines = q.optJSONArray("options").objects().filterNotNull().map {
    "${if (it.optBoolean("is_correct")) "✓" else "○"} ${it.optString("label")}. ${it.optString("text")}" } +
    q.optJSONArray("subparts").objects().filterNotNull().map {
      "${it.optString("label")}) ${it.optString("question")} [${it.optDouble("marks")}]\n${it.optString("model_answer")}" }
  return (lines + q.optString("model_answer") + q.optString("explanation")).filter { it.isNotBlank() }.joinToString("\n")
}

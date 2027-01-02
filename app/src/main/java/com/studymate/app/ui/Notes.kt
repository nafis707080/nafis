package com.studymate.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@HiltViewModel
class NotesViewModel @Inject constructor(repo: NoteRepository,
  @ApplicationContext private val context: Context) : ViewModel() {
  private val dao = repo.dao
  private val dir = File(context.filesDir, "attachments")
  val notes = dao.all()
  var draft by mutableStateOf<Note?>(null)
  var message by mutableStateOf("")
  var editing by mutableStateOf(false)

  /** While editing, changes wait for Save. In reading mode they are stored at once. */
  fun update(n: Note) {
    draft = n
    if (!editing) viewModelScope.launch { dao.save(n) }
  }

  fun attach(uri: Uri) = viewModelScope.launch {
    try {
      val file = withContext(Dispatchers.IO) {
        var name = "file"
        context.contentResolver.query(uri, null, null, null, null)?.use {
          if (it.moveToFirst()) name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        }
        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val ext = name.substringAfterLast('.', "").lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        val stored = UUID.randomUUID().toString() + if (ext.isEmpty()) "" else ".$ext"
        dir.mkdirs()
        context.contentResolver.openInputStream(uri)!!.use { input -> File(dir, stored).outputStream().use { input.copyTo(it) } }
        JSONObject().put("file", stored).put("name", name).put("type", type)
      }
      draft?.let { update(it.copy(files = JSONArray(it.files).put(file).toString())) }
    } catch (e: Exception) { message = "Could not attach: ${e.message}" }
  }

  fun open(a: JSONObject) {
    try {
      val file = File(dir, a.getString("file"))
      require(file.exists()) { "file is missing" }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
      context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.getString("type"))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) { message = "Could not open: ${e.message}" }
  }

  fun save() = viewModelScope.launch {
    draft?.let { dao.save(it.copy(modifiedAt = System.currentTimeMillis())) }
    editing = false
  }

  /** Deletes files for good, except ones another note still uses. */
  fun purge(names: Set<String>, noteId: String, all: List<Note>) {
    names.filter { name -> all.none { it.id != noteId && it.files.contains(name) } }.forEach { File(dir, it).delete() }
  }

  fun delete(n: Note) = viewModelScope.launch {
    dao.delete(n)
    JSONArray(n.files).objects().filterNotNull().forEach { File(dir, it.getString("file")).delete() }
    draft = null
  }
}

private val categories = (1..12).map { "$it" } + listOf("Admission", "Honours", "BCS")
private fun classKey(value: String) = value.removePrefix("Class ").trim().let { if (it in categories) it else "Other" }
private fun chapterNo(value: String) = value.takeWhile { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..25 } ?: 0
private fun chapterTitle(value: String) = if (chapterNo(value) == 0) value else value.dropWhile { it.isDigit() }.trim(' ', '-')
private fun listedSubjects(key: String) = key.toIntOrNull()?.let { grade ->
  listOf("বিজ্ঞান", "মানবিক", "ব্যবসায় শিক্ষা").flatMap { subjectsFor(grade, it) }.distinct() } ?: emptyList()

@Composable
private fun Chips(options: List<String>, value: String, onChange: (String) -> Unit) = LazyRow {
  items(options) { FilterChip(value == it, { onChange(it) }, { Text(it) }, Modifier.padding(end = 4.dp)) }
}

@Composable
fun NotesLibrary(vm: NotesViewModel = hiltViewModel()) {
  val notes by vm.notes.collectAsState(emptyList())
  val custom by hiltViewModel<BookViewModel>().subjects.collectAsState(emptyList())
  var category by rememberSaveable { mutableStateOf("1") }
  var subject by rememberSaveable { mutableStateOf("All") }
  var favourites by rememberSaveable { mutableStateOf(false) }
  var deleting by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf(false) }
  var purging by remember { mutableStateOf(false) }
  var selected by remember { mutableStateOf(setOf<String>()) }
  val pick = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.attach(uri) } }
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
  val d = vm.draft
  val context = LocalContext.current

  if (d == null) {
    val inClass = notes.filter { classKey(it.className) == category }
    val shown = inClass.filter { (subject == "All" || it.subject == subject) && (!favourites || it.favourite) }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Column(pad) {
          Chips(categories + "Other", category) { category = it; subject = "All" }
          Chips(listOf("All") + (listedSubjects(category) + custom.filter { it.category == category }.map { it.name } + inClass.map { it.subject }).distinct(), subject) { subject = it }
          FilterChip(favourites, { favourites = !favourites }, { Text("★ Favourites") })
          Button({
            val now = System.currentTimeMillis()
            vm.editing = true
            vm.draft = Note(UUID.randomUUID().toString(), if (category == "Other") "" else category,
              if (subject == "All") "" else subject, "1", "", "", "[]", false, now, now)
          }) { Text("Add note") }
          if (shown.isEmpty()) Text("No notes here yet.")
        }
      }
      shown.groupBy { it.subject to it.chapter }.entries
        .sortedWith(compareBy({ it.key.first }, { chapterNo(it.key.second) })).forEach { (key, list) ->
          item {
            val number = chapterNo(key.second)
            Text((if (subject == "All") "${key.first}: " else "") +
              (if (number == 0) key.second.ifEmpty { "No chapter" } else "Chapter %02d - %s".format(number, chapterTitle(key.second))),
              pad, style = MaterialTheme.typography.titleMedium)
          }
          items(list, key = { it.id }) {
            ListItem(modifier = Modifier.clickable { vm.editing = false; vm.message = ""; vm.draft = it },
              headlineContent = { Text((if (it.favourite) "★ " else "") + it.title) })
          }
        }
    }
    return
  }

  val stored = notes.firstOrNull { it.id == d.id }
  BackHandler {
    if (!vm.editing) { vm.draft = null; removing = false; selected = emptySet() }
    else if (stored == d || stored == null && d.title.isBlank() && d.body.isBlank()) { vm.editing = false; vm.draft = stored }
    else vm.message = "Tap Save to keep your changes, or Cancel to discard them."
  }
  val files = JSONArray(d.files).objects().filterNotNull()
  Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Row(pad) {
          TextButton({ vm.update(d.copy(favourite = !d.favourite)) }) { Text(if (d.favourite) "★ Favourite" else "☆ Favourite") }
          TextButton({ pick.launch(arrayOf("application/pdf", "image/*", "video/*")) }) { Text("Add file") }
          if (files.isNotEmpty()) TextButton({ removing = !removing; selected = emptySet() }) { Text(if (removing) "Done" else "Delete file") }
        }
        if (vm.message.isNotEmpty()) Text(vm.message, pad, color = MaterialTheme.colorScheme.error)
        if (vm.editing) {
          Column(pad) {
            OutlinedTextField(d.title, { vm.draft = d.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("Title") })
            Text("Class")
            Chips(categories, classKey(d.className)) { vm.draft = d.copy(className = it) }
            Chips(listedSubjects(classKey(d.className)) + custom.filter { it.category == d.className }.map { it.name }, d.subject) { vm.draft = d.copy(subject = it) }
            OutlinedTextField(d.subject, { vm.draft = d.copy(subject = it) }, Modifier.fillMaxWidth(), label = { Text("Subject") })
            Text("Chapter")
            Chips((1..25).map { "$it" }, "${chapterNo(d.chapter)}") { vm.draft = d.copy(chapter = "$it ${chapterTitle(d.chapter)}".trim()) }
            var heading by remember(d.id, chapterNo(d.chapter)) { mutableStateOf(chapterTitle(d.chapter)) }
            OutlinedTextField(heading, { heading = it; vm.draft = d.copy(chapter = "${chapterNo(d.chapter).takeIf { n -> n > 0 } ?: ""} $it".trim()) },
              Modifier.fillMaxWidth(), label = { Text("Chapter title") })
            OutlinedTextField(d.body, { vm.draft = d.copy(body = it) }, Modifier.fillMaxWidth(),
              label = { Text("Note (# heading, - bullet, **bold**)") }, minLines = 6)
          }
        } else {
          Text(d.title, pad, style = MaterialTheme.typography.headlineSmall)
          FormattedText(d.body, pad)
        }
      }
      items(files) { a ->
        val name = a.getString("file")
        Card(pad) {
          Column(Modifier.padding(8.dp)) {
            if (removing) Checkbox(name in selected, { on -> selected = if (on) selected + name else selected - name })
            if (a.optString("type").startsWith("image/")) QuestionImage(name)
            if (a.optString("type").startsWith("video/")) VideoAttachment(name)
            if (a.optString("type") == "application/pdf") PdfPage(name, 0, 300, Modifier.width(150.dp))
            Text("${java.io.File(context.filesDir, "attachments/$name").length() / 1024} KB")
            TextButton({ vm.open(a) }) { Text("${a.optString("type").substringBefore('/').uppercase()}: ${a.optString("name")}") }
          }
        }
      }
      item {
        Column(pad) {
          if (removing && selected.isNotEmpty()) Button({
            vm.update(d.copy(files = JSONArray(files.filter { it.getString("file") !in selected }).toString()))
            removing = false; selected = emptySet()
          }) { Text("Remove ${selected.size} from note") }
          if (!vm.editing && removing && selected.isNotEmpty()) TextButton({ purging = true }) { Text("Delete permanently") }
          if (vm.editing) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ vm.message = ""; vm.save() }, enabled = d.title.isNotBlank()) { Text("Save") }
            OutlinedButton({ vm.message = ""; vm.editing = false; vm.draft = stored }) { Text("Cancel") }
            if (stored != null) TextButton({ deleting = true }) { Text("Delete") }
          }
          Spacer(Modifier.height(80.dp))
        }
      }
    }
    if (!vm.editing) SmallFloatingActionButton({ vm.editing = true; removing = false },
      Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Text("✎") }
  }
  if (purging) AlertDialog(onDismissRequest = { purging = false }, title = { Text("Delete ${selected.size} file(s) for good?") },
    confirmButton = { TextButton({
      vm.update(d.copy(files = JSONArray(files.filter { it.getString("file") !in selected }).toString()))
      vm.purge(selected, d.id, notes); purging = false; removing = false; selected = emptySet()
    }) { Text("Delete") } },
    dismissButton = { TextButton({ purging = false }) { Text("Cancel") } })
  if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete this note?") },
    confirmButton = { TextButton({ deleting = false; vm.editing = false; vm.delete(d) }) { Text("Delete") } },
    dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
}

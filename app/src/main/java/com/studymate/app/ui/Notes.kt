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
      draft?.let { draft = it.copy(files = JSONArray(it.files).put(file).toString()) }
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
    draft = null
  }

  fun delete(n: Note) = viewModelScope.launch {
    dao.delete(n)
    JSONArray(n.files).objects().filterNotNull().forEach { File(dir, it.getString("file")).delete() }
    draft = null
  }
}

@Composable
fun NotesLibrary(vm: NotesViewModel = hiltViewModel()) {
  val notes by vm.notes.collectAsState(emptyList())
  var search by remember { mutableStateOf("") }
  var favourites by remember { mutableStateOf(false) }
  var deleting by remember { mutableStateOf<Note?>(null) }
  val pick = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.attach(uri) } }
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
  val d = vm.draft

  if (d == null) {
    val shown = notes.filter {
      (!favourites || it.favourite) && "class ${it.className} ${it.subject} ${it.chapter} ${it.title} ${it.body}".contains(search.trim(), true)
    }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Button({
          val now = System.currentTimeMillis()
          vm.draft = Note(UUID.randomUUID().toString(), "", "", "", "", "", "[]", false, now, now)
          vm.message = ""
        }, pad) { Text("Add note") }
        OutlinedTextField(search, { search = it }, pad, label = { Text("Search notes") })
        TextButton({ favourites = !favourites }) { Text(if (favourites) "Show all" else "Show favourites") }
      }
      items(shown, key = { it.id }) {
        ListItem(modifier = Modifier.clickable { vm.draft = it; vm.message = "" },
          headlineContent = { Text((if (it.favourite) "★ " else "") + it.title) },
          supportingContent = { Text("Class ${it.className} / ${it.subject} / ${it.chapter}") })
      }
    }
  } else {
    BackHandler { vm.draft = null }
    val saved = notes.any { it.id == d.id }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        OutlinedTextField(d.title, { vm.draft = d.copy(title = it) }, pad, label = { Text("Title") })
        OutlinedTextField(d.className, { vm.draft = d.copy(className = it) }, pad, label = { Text("Class") })
        OutlinedTextField(d.subject, { vm.draft = d.copy(subject = it) }, pad, label = { Text("Subject") })
        OutlinedTextField(d.chapter, { vm.draft = d.copy(chapter = it) }, pad, label = { Text("Chapter") })
        OutlinedTextField(d.body, { vm.draft = d.copy(body = it) }, pad, label = { Text("Note (# heading, - bullet, **bold**)") }, minLines = 5)
        if (d.body.isNotBlank()) FormattedText(d.body, pad)
        TextButton({ vm.draft = d.copy(favourite = !d.favourite) }) { Text(if (d.favourite) "★ Favourite" else "☆ Add to favourites") }
        TextButton({ pick.launch(arrayOf("application/pdf", "image/*")) }) { Text("Attach PDF or image") }
        if (vm.message.isNotEmpty()) Text(vm.message, pad, color = MaterialTheme.colorScheme.error)
      }
      items(JSONArray(d.files).objects().filterNotNull()) { a ->
        TextButton({ vm.open(a) }) { Text("Open ${a.optString("name")}") }
      }
      item {
        Row(pad, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button({ vm.save() }, enabled = d.title.isNotBlank()) { Text("Save") }
          OutlinedButton({ vm.draft = null }) { Text("Cancel") }
          if (saved) TextButton({ deleting = d }) { Text("Delete") }
        }
      }
    }
  }
  deleting?.let { n ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this note?") },
      confirmButton = { TextButton({ vm.delete(n); deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
}

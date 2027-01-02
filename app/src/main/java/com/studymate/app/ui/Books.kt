package com.studymate.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

private fun stored(context: Context, name: String) = File(File(context.filesDir, "attachments"), name)

private fun <T> withPdf(file: File, block: (PdfRenderer) -> T): T? = runCatching {
  ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) }
}.getOrNull()

@Composable
fun PdfPage(name: String, index: Int, width: Int, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val bitmap by produceState<Bitmap?>(null, name, index, width) {
    value = null
    value = withContext(Dispatchers.IO) {
      withPdf(stored(context, name)) { pdf ->
        pdf.openPage(index).use { page ->
          Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(android.graphics.Color.WHITE)
            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          }
        }
      }
    }
  }
  bitmap?.let { Image(it.asImageBitmap(), "PDF page ${index + 1}", modifier) }
}

@HiltViewModel
class BookViewModel @Inject constructor(repo: BookRepository, @ApplicationContext private val context: Context) : ViewModel() {
  private val dao = repo.dao
  val books = dao.books()
  val subjects = dao.subjects()
  var draft by mutableStateOf<Book?>(null)
  var message by mutableStateOf("")

  fun pick(uri: Uri) = viewModelScope.launch {
    message = "Copying…"
    try {
      val name = withContext(Dispatchers.IO) {
        val name = UUID.randomUUID().toString() + ".pdf"
        val target = stored(context, name).also { it.parentFile?.mkdirs() }
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        if (target.length() > 100_000_000 || withPdf(target) { it.pageCount } == null) {
          target.delete()
          error("choose a readable PDF under 100 MB")
        }
        name
      }
      draft = draft?.copy(file = name)
      message = "PDF added"
    } catch (e: Exception) { message = "Could not add: ${e.message}" }
  }

  fun download(b: Book, uri: Uri) = viewModelScope.launch {
    message = try {
      withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { out -> stored(context, b.file).inputStream().use { it.copyTo(out) } } }
      "Downloaded"
    } catch (e: Exception) { "Failed: ${e.message}" }
  }

  fun save(b: Book) = viewModelScope.launch { dao.save(b) }
  fun delete(b: Book) = viewModelScope.launch { dao.delete(b); stored(context, b.file).delete() }
  fun saveSubject(s: CustomSubject, newName: String) = viewModelScope.launch {
    if (s.name.isEmpty()) dao.saveSubject(s.copy(name = newName)) else dao.rename(s, newName)
  }
  fun deleteSubject(s: CustomSubject) = viewModelScope.launch { dao.deleteSubject(s) }
  fun pages(name: String) = withPdf(stored(context, name)) { it.pageCount } ?: 0
}

private val categories = (1..12).map { "$it" } + listOf("Admission", "Honours", "BCS")
private fun listed(cls: String) = cls.toIntOrNull()?.let { g ->
  listOf("বিজ্ঞান", "মানবিক", "ব্যবসায় শিক্ষা").flatMap { subjectsFor(g, it) }.distinct() }

@Composable
fun BookLibrary(vm: BookViewModel = hiltViewModel()) {
  val books by vm.books.collectAsState(emptyList())
  val custom by vm.subjects.collectAsState(emptyList())
  var cls by remember { mutableStateOf("") }
  var subject by remember { mutableStateOf("") }
  var favourites by remember { mutableStateOf(false) }
  var reading by remember { mutableStateOf<Book?>(null) }
  var deleting by remember { mutableStateOf<Book?>(null) }
  var editingSubject by remember { mutableStateOf<CustomSubject?>(null) }
  var managing by remember { mutableStateOf(false) }
  val pick = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.pick(uri) } }
  val download = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
    val b = reading
    if (uri != null && b != null) vm.download(b, uri)
  }

  val open = reading
  if (open != null) {
    val b: Book = open
    var page by remember(b.id) { mutableIntStateOf(0) }
    var zoom by remember { mutableStateOf(false) }
    val count = remember(b.file) { vm.pages(b.file) }
    BackHandler { reading = null }
    Column(Modifier.fillMaxSize()) {
      Row {
        TextButton({ page-- }, enabled = page > 0) { Text("‹ Prev") }
        TextButton({ page++ }, enabled = page < count - 1) { Text("Next ›") }
        TextButton({ zoom = !zoom }) { Text(if (zoom) "Fit" else "Zoom") }
        TextButton({ download.launch("${b.title}.pdf") }) { Text("Download") }
      }
      Text(if (count == 0) "This PDF cannot be opened." else "Page ${page + 1} of $count  ${vm.message}")
      if (count > 0) BoxWithConstraints {
        val full = maxWidth
        Box(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
          PdfPage(b.file, page, 1400, Modifier.width(if (zoom) full * 2 else full))
        }
      }
    }
    return
  }

  vm.draft?.let { d ->
    AlertDialog(onDismissRequest = { vm.draft = null }, title = { Text("Book") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          OutlinedTextField(d.title, { vm.draft = d.copy(title = it) }, label = { Text("Title") })
          Choice("Class", categories, d.className) { vm.draft = d.copy(className = it, subject = "") }
          Choice("Subject", listed(d.className) ?: custom.filter { it.category == d.className }.map { it.name }, d.subject) { vm.draft = d.copy(subject = it) }
          OutlinedTextField(d.description, { vm.draft = d.copy(description = it) }, label = { Text("Chapter or description (optional)") })
          TextButton({ pick.launch(arrayOf("application/pdf")) }) { Text(if (d.file.isEmpty()) "Choose PDF" else "Replace PDF") }
          Text(vm.message)
        }
      },
      confirmButton = { TextButton({ vm.save(d); vm.draft = null },
        enabled = d.title.isNotBlank() && d.className.isNotEmpty() && d.subject.isNotEmpty() && d.file.isNotEmpty()) { Text("Save") } },
      dismissButton = { TextButton({ vm.draft = null }) { Text("Cancel") } })
  }

  val shown = books.filter { (cls.isEmpty() || it.className == cls) && (subject.isEmpty() || it.subject == subject) && (!favourites || it.favourite) }
  Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
    Row {
      Button({ vm.message = ""; vm.draft = Book(UUID.randomUUID().toString(), "", cls, subject, "", "", false, System.currentTimeMillis()) }) { Text("Add book") }
      TextButton({ managing = !managing }) { Text("Custom subjects") }
    }
    Row {
      Choice("Class", categories, cls) { cls = it; subject = "" }
      Choice("Subject", books.filter { cls.isEmpty() || it.className == cls }.map { it.subject }, subject) { subject = it }
      FilterChip(favourites, { favourites = !favourites }, { Text("★") })
    }
    if (managing) Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
      listOf("Admission", "Honours", "BCS").forEach { category ->
        TextButton({ editingSubject = CustomSubject(UUID.randomUUID().toString(), category, "") }) { Text("＋ $category subject") }
        custom.filter { it.category == category }.forEach { s ->
          Row {
            TextButton({ editingSubject = s }) { Text("Rename ${s.name}") }
            TextButton({ vm.deleteSubject(s) }) { Text("Remove") }
          }
        }
      }
    }
    LazyVerticalGrid(GridCells.Adaptive(150.dp)) {
      items(shown, key = { it.id }) { b ->
        Card(Modifier.padding(6.dp)) {
          Column(Modifier.padding(8.dp)) {
            TextButton({ vm.message = ""; reading = b }) { Text("Read") }
            PdfPage(b.file, 0, 300, Modifier.fillMaxWidth())
            Text(b.title, style = MaterialTheme.typography.titleSmall)
            Text("Class ${b.className}, ${b.subject}", style = MaterialTheme.typography.bodySmall)
            Row {
              TextButton({ vm.save(b.copy(favourite = !b.favourite)) }) { Text(if (b.favourite) "★" else "☆") }
              TextButton({ vm.message = ""; vm.draft = b }) { Text("Edit") }
              TextButton({ deleting = b }) { Text("✕") }
            }
          }
        }
      }
    }
  }
  deleting?.let { b ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${b.title}?") },
      confirmButton = { TextButton({ vm.delete(b); deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
  editingSubject?.let { s ->
    var name by remember(s.id) { mutableStateOf(s.name) }
    AlertDialog(onDismissRequest = { editingSubject = null }, title = { Text("${s.category} subject") },
      text = { OutlinedTextField(name, { name = it }) },
      confirmButton = { TextButton({ vm.saveSubject(s, name.trim()); editingSubject = null },
        enabled = name.isNotBlank() && custom.none { it.category == s.category && it.name.equals(name.trim(), true) }) { Text("Save") } },
      dismissButton = { TextButton({ editingSubject = null }) { Text("Cancel") } })
  }
}

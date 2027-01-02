package com.studymate.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Choice(label: String, options: List<String>, value: String, onChange: (String) -> Unit) {
  var open by remember { mutableStateOf(false) }
  Box {
    TextButton({ open = true }) { Text("$label: ${value.ifEmpty { "All" }}") }
    DropdownMenu(open, { open = false }) {
      (listOf("") + options.filter { it.isNotBlank() && it != "0" }.distinct().sortedWith(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))).forEach { o ->
        DropdownMenuItem({ Text(o.ifEmpty { "All" }) }, { onChange(o); open = false })
      }
    }
  }
}

// Imported JSON is untrusted, so only plain file names are accepted.
private val safeName = Regex("[A-Za-z0-9-]+(\\.[a-z0-9]+)?")

@Composable
fun QuestionImage(name: String) {
  if (!safeName.matches(name)) return
  val context = LocalContext.current
  val bitmap = remember(name) {
    val path = File(File(context.filesDir, "attachments"), name).path
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = (bounds.outWidth / 1200).coerceAtLeast(1) })
  }
  if (bitmap == null) Text("Image is missing")
  else Image(bitmap.asImageBitmap(), "Question image", Modifier.fillMaxWidth())
}

@Composable
fun ImagePicker(name: String, onChange: (String) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var error by remember { mutableStateOf("") }
  val pick = rememberLauncherForActivityResult(OpenDocument()) { uri ->
    if (uri != null) scope.launch {
      try {
        val stored = UUID.randomUUID().toString() + ".img"
        withContext(Dispatchers.IO) {
          val dir = File(context.filesDir, "attachments").apply { mkdirs() }
          context.contentResolver.openInputStream(uri)!!.use { input -> File(dir, stored).outputStream().use { input.copyTo(it) } }
        }
        onChange(stored)
      } catch (e: Exception) { error = "Could not add image: ${e.message}" }
    }
  }
  QuestionImage(name)
  Row {
    TextButton({ pick.launch(arrayOf("image/*")) }) { Text(if (name.isEmpty()) "Add image" else "Change image") }
    if (name.isNotEmpty()) TextButton({ onChange("") }) { Text("Remove image") }
  }
  if (error.isNotEmpty()) Text(error)
}

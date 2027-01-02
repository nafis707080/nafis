package com.studymate.app.ui

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studymate.app.data.*

fun csv(rows: List<List<Any>>) = "\uFEFF" + rows.joinToString("\r\n") { row ->
  row.joinToString(",") { cell ->
    var text = cell.toString()
    // Stops spreadsheet apps from running a cell as a formula.
    if (cell is String && text.isNotEmpty() && text[0] in "=+-@") text = "'$text"
    "\"" + text.replace("\"", "\"\"") + "\""
  }
}

@Composable
fun Reports(vm: TuitionViewModel = hiltViewModel(), home: HomeViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val students by vm.students.collectAsState(emptyList())
  val payments by vm.payments.collectAsState(emptyList())
  val attendance by vm.attendance.collectAsState(emptyList())
  val exams by home.exams.collectAsState(emptyList())
  var kind by remember { mutableStateOf("") }
  var message by remember { mutableStateOf("") }
  val save = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
    if (uri != null) {
      val names = students.associate { it.id to it.name }
      val rows: List<List<Any>> = when (kind) {
        "payments" -> listOf(listOf("Student", "Date", "Amount", "Method")) +
          payments.map { listOf(names[it.studentId] ?: "", it.date, it.amount, it.method) }
        "attendance" -> listOf(listOf("Student", "Date", "Time", "Status")) +
          attendance.map { listOf(names[it.studentId] ?: "", it.date, time12(it.time), it.status) }
        else -> listOf(listOf("Exam", "Submitted", "Score", "Total")) +
          exams.map { listOf(it.title, if (it.submitted) "Yes" else "No", it.score, it.total) }
      }
      message = try {
        context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(csv(rows)) }
        "Report saved"
      } catch (e: Exception) { "Failed: ${e.message}" }
    }
  }
  Column(Modifier.padding(16.dp)) {
    Text("CSV reports", style = MaterialTheme.typography.titleMedium)
    listOf("payments", "attendance", "exams").forEach { name ->
      TextButton({ kind = name; save.launch("$name.csv") }) { Text("Export $name") }
    }
    Text(message)
  }
}

/** Question paper without answers, with wrapped text and page breaks. */
fun writeExamPdf(context: Context, uri: Uri, exam: Exam, key: Boolean = false) {
  val lines = listOf(exam.title, org.json.JSONObject(exam.answers).optString("header"), "Total marks: ${exam.total}") + exam.questions().mapIndexed { i, q ->
    val body = q.optString(if (q.optString("type") == "CQ") "stimulus" else "question")
    val extra = q.optJSONArray("options").objects().filterNotNull().map { "    ${it.optString("label")}. ${it.optString("text")}" } +
      q.optJSONArray("subparts").objects().filterNotNull().map { "    ${it.optString("label")}) ${it.optString("question")} [${it.optDouble("marks")}]" }
    val answers = if (!key) emptyList() else {
      val parts = q.optJSONArray("subparts").objects().filterNotNull().map { "    ${it.optString("label")}) ${it.optString("model_answer")}" }
      val single = correctLabels(q).joinToString().ifEmpty { q.optString("model_answer") }
      listOf("    Answer: ${single.ifBlank { if (parts.isEmpty()) "not provided" else "" }}") + parts
    }
    (listOf("${i + 1}. $body [${q.optDouble("marks")}]") + extra + answers).joinToString("\n")
  }
  val images = listOf("", "", "") + exam.questions().map { it.optString("image") }
  val paint = TextPaint().apply { textSize = 12f; isAntiAlias = true }
  val document = PdfDocument()
  try {
    var number = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
    var y = 40f
    lines.forEachIndexed { index, block ->
      // One layout per line keeps a long question from running off the page.
      block.split("\n").forEach { line ->
        val layout = StaticLayout.Builder.obtain(line, 0, line.length, paint, 515).build()
        if (y + layout.height > 802f && y > 40f) {
          document.finishPage(page)
          page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
          y = 40f
        }
        page.canvas.save()
        page.canvas.translate(40f, y)
        layout.draw(page.canvas)
        page.canvas.restore()
        y += layout.height + 4f
      }
      val name = images[index]
      if (Regex("[A-Za-z0-9-]+(\\.[a-z0-9]+)?").matches(name)) {
        val path = java.io.File(java.io.File(context.filesDir, "attachments"), name).path
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        val bitmap = android.graphics.BitmapFactory.decodeFile(path,
          android.graphics.BitmapFactory.Options().apply { inSampleSize = (bounds.outWidth / 1000).coerceAtLeast(1) })
        if (bitmap != null) {
          val scale = minOf(1f, 400f / bitmap.width, 300f / bitmap.height)
          val height = bitmap.height * scale
          if (y + height > 802f) {
            document.finishPage(page)
            page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
            y = 40f
          }
          page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(40f, y, 40f + bitmap.width * scale, y + height), null)
          y += height
        }
      }
      y += 10f
    }
    document.finishPage(page)
    context.contentResolver.openOutputStream(uri, "wt")!!.use { document.writeTo(it) }
  } finally { document.close() }
}

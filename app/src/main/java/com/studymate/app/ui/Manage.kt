package com.studymate.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class ManageViewModel @Inject constructor(private val repo: ManageRepository) : ViewModel() {
  val groups = repo.groups
  fun rename(old: Group, new: Group) = viewModelScope.launch { repo.rename(old, new) }
}

@Composable
fun ManageSection(vm: ManageViewModel = hiltViewModel()) {
  val groups by vm.groups.collectAsState(emptyList())
  var show by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<Group?>(null) }
  Column(Modifier.padding(16.dp)) {
    TextButton({ show = !show }) { Text("Manage class, subject and chapter names") }
    if (show) groups.forEach { g ->
      TextButton({ editing = g }) { Text("Class ${g.className} / ${g.subject} / ${g.chapter}") }
    }
  }
  editing?.let { g ->
    var cls by remember(g) { mutableStateOf(g.className) }
    var subject by remember(g) { mutableStateOf(g.subject) }
    var chapter by remember(g) { mutableStateOf(g.chapter) }
    AlertDialog(onDismissRequest = { editing = null }, title = { Text("Rename") },
      text = { Column {
        OutlinedTextField(cls, { cls = it }, label = { Text("Class") })
        OutlinedTextField(subject, { subject = it }, label = { Text("Subject") })
        OutlinedTextField(chapter, { chapter = it }, label = { Text("Chapter") })
      } },
      confirmButton = { TextButton({ vm.rename(g, Group(cls.trim(), subject.trim(), chapter.trim())); editing = null },
        enabled = cls.isNotBlank() && subject.isNotBlank() && chapter.isNotBlank()) { Text("Save") } },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

/** Light formatting: lines starting with "# " are headings, "- " bullets, and **text** is bold. */
@Composable
fun FormattedText(source: String, modifier: Modifier = Modifier) {
  Column(modifier) {
    source.lines().forEach { line ->
      val heading = line.startsWith("# ")
      val body = if (heading) line.drop(2) else if (line.startsWith("- ")) "• " + line.drop(2) else line
      val styled = androidx.compose.ui.text.buildAnnotatedString {
        body.split("**").forEachIndexed { i, part ->
          val start = length
          append(part)
          if (i % 2 == 1) addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), start, length)
        }
      }
      Text(styled, style = if (heading) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
    }
  }
}

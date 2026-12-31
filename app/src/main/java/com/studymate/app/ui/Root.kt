package com.studymate.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.studymate.app.data.AcademicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class AcademicViewModel @Inject constructor(repo: AcademicRepository) : ViewModel() {
  val classes = repo.classes
  init { viewModelScope.launch { repo.seed() } }
}

private enum class Dest(val label: String) { Home("Home"), Exams("Exams"), Library("Library"), Tuition("Tuition"), More("More") }
private val icons = listOf(Icons.Default.Home, Icons.Default.Edit, Icons.Default.List, Icons.Default.Person, Icons.Default.Settings)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyMateRoot() {
  val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF7FD1C1))
    else lightColorScheme(primary = Color(0xFF00695C))
  MaterialTheme(colorScheme = colors) {
    val nav = rememberNavController()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route ?: Dest.Home.name
    Scaffold(
      topBar = { TopAppBar(title = { Text(current) }) },
      bottomBar = {
        NavigationBar {
          Dest.entries.forEach { tab ->
            NavigationBarItem(
              selected = current == tab.name,
              onClick = {
                nav.navigate(tab.name) {
                  popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                  launchSingleTop = true; restoreState = true
                }
              },
              icon = { Icon(icons[tab.ordinal], null) }, label = { Text(tab.label) })
          }
        }
      }
    ) { pad ->
      NavHost(nav, Dest.Home.name, Modifier.padding(pad).fillMaxSize()) {
        composable(Dest.Home.name) { Home() }
        composable(Dest.Exams.name) { Empty("No exams yet. Exam Center arrives in Milestone 3.") }
        composable(Dest.Library.name) { Library() }
        composable(Dest.Tuition.name) { Empty("No students yet. Tuition Manager arrives in Milestone 5.") }
        composable(Dest.More.name) { Empty("Your data stays on this phone. Backup arrives in Milestone 6.") }
      }
    }
  }
}

@Composable private fun Empty(text: String) = Text(text, Modifier.padding(24.dp))

@Composable
private fun Home(vm: AcademicViewModel = hiltViewModel()) {
  val classes by vm.classes.collectAsState(emptyList())
  LazyColumn(Modifier.fillMaxSize()) {
    items(classes, key = { it.id }) { ListItem(headlineContent = { Text(it.name) }) }
  }
}

@Composable
private fun Library() {
  var selected by rememberSaveable { mutableIntStateOf(0) }
  val names = listOf("Notes", "Question Bank")
  Column {
    TabRow(selected) { names.forEachIndexed { i, n -> Tab(selected == i, { selected = i }, text = { Text(n) }) } }
    if (selected == 0) Empty("No notes yet. Notes arrive in Milestone 4.") else QuestionBank()
  }
}

package com.studymate.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

private val colors = mapOf("Sleep" to Color(0xFF5C6BC0), "Tuition" to Color(0xFF00897B), "Study" to Color(0xFFFFA000),
  "Personal" to Color(0xFFD81B60), "Meals" to Color(0xFF7CB342), "Other" to Color(0xFF8D6E63), "Free" to Color(0xFFB0BEC5))

private fun minute(time: String) = LocalTime.parse(time).toSecondOfDay() / 60
private fun clock(m: Int) = time12("%02d:%02d".format(java.util.Locale.US, m / 60 % 24, m % 60))
private fun Activity.slot() = Slot(id, title, minute(startTime), minute(endTime), category, day, date, replaces)

@HiltViewModel
class ScheduleViewModel @Inject constructor(repo: ActivityRepository) : ViewModel() {
  private val dao = repo.dao
  val activities = dao.all()
  fun save(items: List<Activity>) = viewModelScope.launch { dao.save(items) }
  fun delete(id: String) = viewModelScope.launch { dao.delete(id) }
}

@Composable
fun ScheduleScreen(vm: ScheduleViewModel = hiltViewModel()) {
  val all by vm.activities.collectAsState(emptyList())
  val today = LocalDate.now()
  var date by remember { mutableStateOf(today.toString()) }
  var editing by remember { mutableStateOf<Activity?>(null) }
  var deleting by remember { mutableStateOf<Activity?>(null) }
  var copyTo by remember { mutableStateOf(today.plusDays(1).toString()) }
  val byId = all.associateBy { it.id }
  val plan = dayPlan(all.map { it.slot() }, LocalDate.parse(date))
  val totals = distribution(plan)
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)

  LazyColumn(Modifier.fillMaxSize()) {
    item {
      Column(pad) {
        Row {
          FilterChip(date == today.toString(), { date = today.toString() }, { Text("Today") }, Modifier.padding(end = 8.dp))
          FilterChip(date == today.plusDays(1).toString(), { date = today.plusDays(1).toString() }, { Text("Tomorrow") })
        }
        DateButton("Date", date) { date = it }
        Canvas(Modifier.size(200.dp).padding(20.dp)) {
          var start = -90f
          colors.forEach { (name, color) ->
            val sweep = (totals[name] ?: 0) * 360f / 1440f
            drawArc(color, start, sweep, false, style = Stroke(36.dp.toPx()))
            start += sweep
          }
        }
        colors.forEach { (name, color) ->
          val m = totals[name] ?: 0
          if (m > 0) Text("● $name: ${m / 60} h ${m % 60} min", color = color)
        }
        Button({ editing = Activity(UUID.randomUUID().toString(), "", "", "", "Study", "", LocalDate.parse(date).dayOfWeek.value, date, "") }) {
          Text("＋ Add activity")
        }
        val clashes = plan.flatMapIndexed { i, a -> plan.drop(i + 1).filter { overlaps(a, it) }.map { "${a.title} and ${it.title}" } }
        clashes.forEach { Text("Overlap: $it", color = MaterialTheme.colorScheme.error) }
      }
    }
    items(plan, key = { it.id }) { s ->
      val a = byId[s.id] ?: return@items
      Card(pad) {
        Column(Modifier.padding(12.dp)) {
          Text("${clock(s.start)} – ${clock(s.end)}  ${s.title}")
          Text("${s.category}${if (a.date.isEmpty()) ", weekly" else ""}  ${a.note}", style = MaterialTheme.typography.bodySmall)
          Row {
            TextButton({ editing = a }) { Text("Edit / move") }
            TextButton({ deleting = a }) { Text("Delete") }
          }
        }
      }
    }
    item {
      Column(pad) {
        Text("Free time", style = MaterialTheme.typography.titleMedium)
        val used = plan.flatMap { it.minutes() }.toHashSet()
        var m = 0
        val free = mutableListOf<String>()
        while (m < 1440) {
          if (m in used) m++ else {
            val from = m
            while (m < 1440 && m !in used) m++
            free += "${clock(from)} – ${clock(m)}"
          }
        }
        free.forEach { Text(it) }
        DateButton("Copy this day to", copyTo) { copyTo = it }
        TextButton({
          vm.save(plan.mapNotNull { byId[it.id] }.map { it.copy(id = UUID.randomUUID().toString(), date = copyTo, replaces = "") })
          date = copyTo
        }, enabled = plan.isNotEmpty() && copyTo != date) { Text("Copy schedule") }
      }
    }
  }

  deleting?.let { a ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${a.title}?") },
      text = { if (a.date.isEmpty()) Text("Delete only on $date, or every week?") },
      confirmButton = {
        Row {
          if (a.date.isEmpty()) TextButton({
            vm.save(listOf(a.copy(id = UUID.randomUUID().toString(), category = "Removed", date = date, replaces = a.id))); deleting = null
          }) { Text("This date") }
          // A changed single date goes back to the weekly activity when deleted.
          TextButton({ vm.delete(a.id); deleting = null }) { Text(if (a.date.isEmpty()) "Every week" else "Delete") }
        }
      },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }

  editing?.let { a ->
    val isNew = a.id !in byId
    var title by remember(a.id) { mutableStateOf(a.title) }
    var start by remember(a.id) { mutableStateOf(a.startTime) }
    var end by remember(a.id) { mutableStateOf(a.endTime) }
    var category by remember(a.id) { mutableStateOf(a.category) }
    var note by remember(a.id) { mutableStateOf(a.note) }
    var weekly by remember(a.id) { mutableStateOf(!isNew && a.date.isEmpty()) }
    var days by remember(a.id) { mutableStateOf(setOf(a.day)) }
    AlertDialog(onDismissRequest = { editing = null }, title = { Text("Activity") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          OutlinedTextField(title, { title = it }, label = { Text("Title") })
          TimeButton("Start", start) { start = it }
          TimeButton("Finish", end) { end = it }
          LazyRow { items(colors.keys.filter { it != "Free" }) { FilterChip(category == it, { category = it }, { Text(it) }) } }
          OutlinedTextField(note, { note = it }, label = { Text("Description (optional)") })
          Row {
            FilterChip(!weekly, { weekly = false }, { Text("Only $date") }, Modifier.padding(end = 8.dp))
            if (isNew || a.date.isEmpty()) FilterChip(weekly, { weekly = true }, { Text("Weekly") })
          }
          if (weekly) LazyRow {
            items(week) { d -> FilterChip(d in days, { days = if (d in days) days - d else days + d }, { Text(dayName(d)) }) }
          }
        }
      },
      confirmButton = {
        TextButton({
          val base = a.copy(title = title.trim(), startTime = start, endTime = end, category = category, note = note)
          val items = if (weekly) days.mapIndexed { i, d ->
            base.copy(id = if (i == 0 && !isNew) a.id else UUID.randomUUID().toString(), day = d, date = "", replaces = "") }
          else if (!isNew && a.date.isEmpty()) listOf(base.copy(id = UUID.randomUUID().toString(), date = date, replaces = a.id))
          else listOf(base.copy(date = date))
          vm.save(items); editing = null
        }, enabled = title.isNotBlank() && start.isNotEmpty() && end.isNotEmpty() && start != end && (!weekly || days.isNotEmpty())) { Text("Save") }
      },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

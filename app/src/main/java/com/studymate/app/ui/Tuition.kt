package com.studymate.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class TuitionViewModel @Inject constructor(repo: TuitionRepository) : ViewModel() {
  private val dao = repo.dao
  val students = dao.students()
  val attendance = dao.attendance()
  val payments = dao.payments()
  val schedules = dao.schedules()
  fun addSlot(s: Schedule) = viewModelScope.launch { dao.addSlot(s) }
  fun removeSlot(s: Schedule) = viewModelScope.launch { dao.removeSlot(s) }
  fun removePayment(p: Payment) = viewModelScope.launch { dao.removePayment(p) }
  fun save(s: Student) = viewModelScope.launch { dao.saveStudent(s) }
  fun mark(id: String, status: String) = viewModelScope.launch { dao.mark(Attendance(id, LocalDate.now().toString(), status)) }
  fun pay(id: String, amount: Long, method: String) = viewModelScope.launch {
    dao.pay(Payment(UUID.randomUUID().toString(), id, amount, LocalDate.now().toString(), method))
  }
}

private fun due(s: Student, payments: List<Payment>) =
  dueAmount(s.fee, s.joined, YearMonth.now(), payments.filter { it.studentId == s.id }.sumOf { it.amount })

@Composable
fun TuitionSummary(vm: TuitionViewModel = hiltViewModel()) {
  val students by vm.students.collectAsState(emptyList())
  val payments by vm.payments.collectAsState(emptyList())
  val active = students.filter { it.active }
  val month = YearMonth.now().toString()
  val schedules by vm.schedules.collectAsState(emptyList())
  val today = schedules.filter { it.day == LocalDate.now().dayOfWeek.value }
    .mapNotNull { s -> active.firstOrNull { it.id == s.studentId }?.let { "${s.startTime} ${it.name}" } }
  Card(Modifier.fillMaxWidth().padding(16.dp)) {
    Column(Modifier.padding(16.dp)) {
      Text("Active students: ${active.size}")
      Text("Today's classes: ${today.joinToString().ifEmpty { "none" }}")
      Text("Outstanding: ৳${active.sumOf { due(it, payments).coerceAtLeast(0) }}")
      Text("Received this month: ৳${payments.filter { it.date.startsWith(month) }.sumOf { it.amount }}")
    }
  }
}

@Composable
fun Tuition(vm: TuitionViewModel = hiltViewModel()) {
  val students by vm.students.collectAsState(emptyList())
  val attendance by vm.attendance.collectAsState(emptyList())
  val payments by vm.payments.collectAsState(emptyList())
  var openId by rememberSaveable { mutableStateOf("") }
  val schedules by vm.schedules.collectAsState(emptyList())
  var removing by remember { mutableStateOf<Payment?>(null) }
  var invoiceId by rememberSaveable { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val invoice = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { uri ->
    val p = payments.firstOrNull { it.id == invoiceId }
    val s = students.firstOrNull { it.id == p?.studentId }
    if (uri != null && p != null && s != null) scope.launch {
      note = try { withContext(Dispatchers.IO) { writeInvoice(context, uri, s, p, due(s, payments)) }; "Invoice saved" }
      catch (e: Exception) { "Could not save invoice: ${e.message}" }
    }
  }
  var editing by remember { mutableStateOf<Student?>(null) }
  val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
  val student = students.firstOrNull { it.id == openId }

  if (student == null) {
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Button({ editing = Student(UUID.randomUUID().toString(), "", "", "", 0, YearMonth.now().toString(), true) }, pad) { Text("Add student") }
      }
      items(students, key = { it.id }) { s ->
        ListItem(headlineContent = { Text(s.name) },
          supportingContent = { Text("Class ${s.className}, due ৳${due(s, payments)}${if (s.active) "" else ", inactive"}") },
          trailingContent = { TextButton({ openId = s.id }) { Text("Open") } })
      }
    }
  } else {
    BackHandler { openId = "" }
    var amount by rememberSaveable(student.id) { mutableStateOf("") }
    var method by rememberSaveable(student.id) { mutableStateOf("Cash") }
    val days = attendance.filter { it.studentId == student.id }
    val month = days.filter { it.date.startsWith(YearMonth.now().toString()) }
    val present = month.count { it.status == "Present" }
    val held = month.count { it.status == "Present" || it.status == "Absent" }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Column(pad) {
          Text(student.name, style = MaterialTheme.typography.titleLarge)
          Text("${student.phone}\nFee ৳${student.fee}, from ${student.joined}\nDue ৳${due(student, payments)}")
          TextButton({ editing = student }) { Text("Edit profile") }
          Text("Today: ${days.firstOrNull { it.date == LocalDate.now().toString() }?.status ?: "not marked"}")
          Button({ vm.mark(student.id, "Present") }) { Text("Mark present") }
          Row {
            TextButton({ vm.mark(student.id, "Absent") }) { Text("Absent") }
            TextButton({ vm.mark(student.id, "Cancelled") }) { Text("Cancelled") }
            TextButton({ vm.mark(student.id, "Rescheduled") }) { Text("Rescheduled") }
          }
          Text("This month: $present of $held present")
          AttendanceCalendar(days)
          ScheduleSection(student.id, schedules.filter { it.studentId == student.id }, { vm.addSlot(it) }, { vm.removeSlot(it) })
          OutlinedTextField(amount, { amount = it }, label = { Text("Payment amount (৳)") })
          OutlinedTextField(method, { method = it }, label = { Text("Method") })
          val value = amount.toLongOrNull() ?: 0L
          Button({ vm.pay(student.id, value, method); amount = "" }, enabled = value > 0) { Text("Record payment") }
        }
      }
      item { if (note.isNotEmpty()) Text(note, pad) }
      items(payments.filter { it.studentId == student.id }) { p ->
        Column(pad) {
          Text("${p.date}: ৳${p.amount}, ${p.method}")
          Row {
            TextButton({ invoiceId = p.id; invoice.launch("invoice-${p.date}.pdf") }) { Text("PDF invoice") }
            TextButton({ removing = p }) { Text("Delete") }
          }
        }
      }
      items(days) { Text("${it.date}: ${it.status}", pad) }
    }
  }

  removing?.let { p ->
    AlertDialog(onDismissRequest = { removing = null }, title = { Text("Delete payment of ৳${p.amount}?") },
      confirmButton = { TextButton({ vm.removePayment(p); removing = null }) { Text("Delete") } },
      dismissButton = { TextButton({ removing = null }) { Text("Cancel") } })
  }

  editing?.let { s ->
    var name by remember(s.id) { mutableStateOf(s.name) }
    var phone by remember(s.id) { mutableStateOf(s.phone) }
    var grade by remember(s.id) { mutableStateOf(s.className) }
    var fee by remember(s.id) { mutableStateOf(s.fee.toString()) }
    var joined by remember(s.id) { mutableStateOf(s.joined) }
    var active by remember(s.id) { mutableStateOf(s.active) }
    val valid = name.isNotBlank() && (fee.toLongOrNull() ?: -1L) >= 0L && runCatching { YearMonth.parse(joined) }.isSuccess
    AlertDialog(onDismissRequest = { editing = null }, title = { Text("Student") },
      text = {
        LazyColumn {
          item {
            OutlinedTextField(name, { name = it }, label = { Text("Name") })
            OutlinedTextField(phone, { phone = it }, label = { Text("Phone") })
            OutlinedTextField(grade, { grade = it }, label = { Text("Class") })
            OutlinedTextField(fee, { fee = it }, label = { Text("Monthly fee (৳)") })
            OutlinedTextField(joined, { joined = it }, label = { Text("Start month (2026-12)") })
            TextButton({ active = !active }) { Text(if (active) "Active (tap to change)" else "Inactive (tap to change)") }
          }
        }
      },
      confirmButton = { TextButton({
        vm.save(Student(s.id, name.trim(), phone, grade, fee.toLong(), joined, active)); editing = null
      }, enabled = valid) { Text("Save") } },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

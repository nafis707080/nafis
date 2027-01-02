package com.studymate.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import java.time.LocalTime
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
  fun addSlots(slots: List<Schedule>) = viewModelScope.launch { slots.forEach { dao.addSlot(it) } }
  fun removeSlot(s: Schedule) = viewModelScope.launch { dao.removeSlot(s) }
  fun removePayment(p: Payment) = viewModelScope.launch { dao.removePayment(p) }
  fun save(s: Student, slots: List<Schedule>) = viewModelScope.launch {
    dao.saveStudent(s)
    slots.forEach { dao.addSlot(it) }
  }
  fun delete(id: String) = viewModelScope.launch { dao.deleteStudent(id) }
  fun mark(id: String, status: String, time: String, newDate: String = "", newStart: String = "", newEnd: String = "", reason: String = "") = viewModelScope.launch {
    dao.mark(Attendance(id, LocalDate.now().toString(), status, time.ifEmpty { LocalTime.now().toString().take(5) }, newDate, newStart, newEnd, reason))
  }
  fun pay(id: String, amount: Long, method: String, date: String): String {
    val payment = Payment(UUID.randomUUID().toString(), id, amount, date, method)
    viewModelScope.launch { dao.pay(payment) }
    return payment.id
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
    .mapNotNull { s -> active.firstOrNull { it.id == s.studentId }?.let { "${time12(s.startTime)} ${it.name}" } }
  Card(Modifier.fillMaxWidth().padding(16.dp)) {
    Column(Modifier.padding(16.dp)) {
      Text("Active students: ${active.size}")
      Text("Today's classes: ${today.joinToString().ifEmpty { "none" }}")
      Text("Outstanding: ৳${active.sumOf { due(it, payments).coerceAtLeast(0) }}")
      Text("Received today: ৳${payments.filter { it.date == LocalDate.now().toString() }.sumOf { it.amount }}")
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
  var contacts by rememberSaveable { mutableStateOf(false) }
  var guardians by rememberSaveable { mutableStateOf(false) }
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
        TextButton({ contacts = !contacts }, pad) { Text(if (contacts) "Hide contacts" else "Contacts") }
        if (contacts) Column(pad) {
          Row {
            FilterChip(!guardians, { guardians = false }, { Text("Students") }, Modifier.padding(end = 8.dp))
            FilterChip(guardians, { guardians = true }, { Text("Guardians") })
          }
          students.forEach { s ->
            val numbers = if (guardians) listOf("Father" to s.fatherPhone, "Mother" to s.motherPhone) else listOf("Student" to s.phone)
            numbers.filter { it.second.isNotBlank() }.forEach { (who, number) ->
              TextButton({
                // Opens the dialer only; the call is not placed automatically.
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) }
              }) { Text("${s.name} ($who): $number") }
            }
          }
        }
      }
      items(students, key = { it.id }) { s ->
        ListItem(headlineContent = { Text(s.name) },
          supportingContent = { Text("Class ${s.className}, ${s.subjects.replace("|", ", ")}\n due ৳${due(s, payments)}${if (s.active) "" else ", inactive"}") },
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
    var classTime by rememberSaveable(student.id) { mutableStateOf("") }
    var payDate by rememberSaveable(student.id) { mutableStateOf(LocalDate.now().toString()) }
    var show by rememberSaveable(student.id) { mutableStateOf("All") }
    var removeStudent by remember(student.id) { mutableStateOf(false) }
    var moving by remember(student.id) { mutableStateOf(false) }
    var newDate by rememberSaveable(student.id) { mutableStateOf(LocalDate.now().toString()) }
    var newStart by rememberSaveable(student.id) { mutableStateOf("") }
    var newEnd by rememberSaveable(student.id) { mutableStateOf("") }
    var year by rememberSaveable(student.id) { mutableStateOf("") }
    var monthNo by rememberSaveable(student.id) { mutableStateOf("") }
    val filtered = days.filter { (year.isEmpty() || it.date.take(4) == year) && (monthNo.isEmpty() || it.date.substring(5, 7) == monthNo) }
    var reason by remember(student.id) { mutableStateOf("") }
    if (moving) AlertDialog(onDismissRequest = { moving = false }, title = { Text("Reschedule to") },
      text = { Column {
        DateButton("Date", newDate) { newDate = it }
        TimeButton("Start", newStart) { newStart = it }
        TimeButton("Finish", newEnd) { newEnd = it }
        OutlinedTextField(reason, { reason = it }, label = { Text("Reason (optional)") })
      } },
      confirmButton = { TextButton({ vm.mark(student.id, "Rescheduled", classTime, newDate, newStart, newEnd, reason); moving = false },
        enabled = newStart.isNotEmpty() && newEnd > newStart) { Text("Save") } },
      dismissButton = { TextButton({ moving = false }) { Text("Cancel") } })
    val held = month.count { it.status == "Present" || it.status == "Absent" }
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Column(pad) {
          Text(student.name, style = MaterialTheme.typography.titleLarge)
          Text("${student.subjects.replace("|", ", ")}\nStudent: ${student.phone}\nFather: ${student.fatherPhone}\nMother: ${student.motherPhone}\nAddress: ${student.address}\nFee ৳${student.fee}, from ${student.joined}\nDue ৳${due(student, payments)}")
          Row {
            TextButton({ editing = student }) { Text("Edit profile") }
            TextButton({ removeStudent = true }) { Text("Delete student", color = MaterialTheme.colorScheme.error) }
          }
          if (removeStudent) AlertDialog(onDismissRequest = { removeStudent = false }, title = { Text("Delete ${student.name}?") },
            text = { Text("Attendance, payments and schedule are deleted too. To keep them, set the student inactive instead.") },
            confirmButton = { TextButton({ removeStudent = false; openId = ""; vm.delete(student.id) }) { Text("Delete") } },
            dismissButton = { TextButton({ removeStudent = false }) { Text("Cancel") } })
          Text("Today: ${days.firstOrNull { it.date == LocalDate.now().toString() }?.let { "${it.status} ${time12(it.time)}" } ?: "not marked"}")
          TimeButton("Time (empty = now)", classTime) { classTime = it }
          Button({ vm.mark(student.id, "Present", classTime) }) { Text("Mark present") }
          Row {
            TextButton({ vm.mark(student.id, "Absent", classTime) }) { Text("Absent") }
            TextButton({ vm.mark(student.id, "Cancelled", classTime) }) { Text("Cancelled") }
            TextButton({ moving = true }) { Text("Rescheduled") }
          }
          Text("This month: $present of $held present")
          AttendanceCalendar(days)
          ScheduleSection(student.id, schedules.filter { it.studentId == student.id }, { vm.addSlots(it) }, { vm.removeSlot(it) })
          OutlinedTextField(amount, { amount = it }, label = { Text("Payment amount (৳)") })
          Choice("Paid into", listOf("Cash", "Bank", "bKash", "Nagad") + payments.map { it.method }, method) { method = it.ifEmpty { "Cash" } }
          DateButton("Paid on", payDate) { payDate = it }
          val value = amount.toLongOrNull() ?: 0L
          Button({
            invoiceId = vm.pay(student.id, value, method, payDate); amount = ""
            invoice.launch("receipt-$payDate.pdf")
          }, enabled = value > 0) { Text("Record payment and download receipt") }
        }
      }
      item { if (note.isNotEmpty()) Text(note, pad) }
      items(payments.filter { it.studentId == student.id }) { p ->
        Column(pad) {
          Text("${p.date}: ৳${p.amount}, ${p.method}")
          Row {
            TextButton({ invoiceId = p.id; invoice.launch("invoice-${p.date}.pdf") }) { Text("Download receipt") }
            TextButton({ removing = p }) { Text("Delete") }
          }
        }
      }
      item {
        Column(pad) {
          Text("Attendance history", style = MaterialTheme.typography.titleMedium)
          Row {
            Choice("Year", days.map { it.date.take(4) }, year) { year = it }
            Choice("Month", (1..12).map { "%02d".format(it) }, monthNo) { monthNo = it }
          }
          LazyRow {
            items(listOf("All", "Present", "Absent", "Cancelled", "Rescheduled")) { f ->
              val count = if (f == "All") filtered.size else filtered.count { it.status == f }
              FilterChip(show == f, { show = f }, { Text("$f ($count)") }, Modifier.padding(end = 4.dp))
            }
          }
        }
      }
      items(filtered.filter { show == "All" || it.status == show }) {
        Text("${it.date} ${dayName(LocalDate.parse(it.date).dayOfWeek.value)} ${time12(it.time)}: ${it.status}" + if (it.newDate.isEmpty()) "" else " to ${it.newDate}, ${time12(it.newStart)} - ${time12(it.newEnd)}" + if (it.reason.isEmpty()) "" else " (${it.reason})", pad)
      }
    }
  }

  removing?.let { p ->
    AlertDialog(onDismissRequest = { removing = null }, title = { Text("Delete payment of ৳${p.amount}?") },
      confirmButton = { TextButton({ vm.removePayment(p); removing = null }) { Text("Delete") } },
      dismissButton = { TextButton({ removing = null }) { Text("Cancel") } })
  }

  editing?.let { s ->
    val isNew = students.none { it.id == s.id }
    var name by remember(s.id) { mutableStateOf(s.name) }
    var phone by remember(s.id) { mutableStateOf(s.phone) }
    var grade by remember(s.id) { mutableStateOf(s.className) }
    var group by remember(s.id) { mutableStateOf("বিজ্ঞান") }
    var subjects by remember(s.id) { mutableStateOf(s.subjects.split("|").filter { it.isNotEmpty() }.toSet()) }
    var fee by remember(s.id) { mutableStateOf(if (isNew) "" else s.fee.toString()) }
    var joined by remember(s.id) { mutableStateOf(s.joined) }
    var address by remember(s.id) { mutableStateOf(s.address) }
    var father by remember(s.id) { mutableStateOf(s.fatherPhone) }
    var mother by remember(s.id) { mutableStateOf(s.motherPhone) }
    var active by remember(s.id) { mutableStateOf(s.active) }
    var classDays by remember(s.id) { mutableStateOf(setOf<Int>()) }
    var start by remember(s.id) { mutableStateOf("") }
    var end by remember(s.id) { mutableStateOf("") }
    val scheduleOk = classDays.isEmpty() || start.isNotEmpty() && end > start
    val valid = name.isNotBlank() && grade.isNotBlank() && (fee.toLongOrNull() ?: -1L) >= 0L && scheduleOk &&
      runCatching { YearMonth.parse(joined) }.isSuccess
    AlertDialog(onDismissRequest = { editing = null }, title = { Text("Student") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          OutlinedTextField(name, { name = it }, label = { Text("Name") })
          OutlinedTextField(phone, { phone = it }, label = { Text("Student phone") })
          OutlinedTextField(father, { father = it }, label = { Text("Father's phone") })
          OutlinedTextField(mother, { mother = it }, label = { Text("Mother's phone") })
          OutlinedTextField(address, { address = it }, label = { Text("Address") })
          Text("Class")
          LazyRow {
            items((1..12).map { it.toString() }) { c ->
              FilterChip(grade == c, { if (grade != c) subjects = emptySet(); grade = c }, { Text(c) }, Modifier.padding(end = 4.dp))
            }
          }
          val number = grade.toIntOrNull() ?: 0
          if (number >= 9) LazyRow {
            items(listOf("বিজ্ঞান", "মানবিক", "ব্যবসায় শিক্ষা")) { g ->
              FilterChip(group == g, { group = g }, { Text(g) }, Modifier.padding(end = 4.dp))
            }
          }
          if (number > 0) Text("Subjects (${subjects.size} selected)")
          subjectsFor(number, group).forEach { subject ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(subject in subjects, { on -> subjects = if (on) subjects + subject else subjects - subject })
              Text(subject)
            }
          }
          if (isNew) DayTimeFields(classDays, start, end, { classDays = it }, { start = it }, { end = it })
          OutlinedTextField(fee, { fee = it }, label = { Text("Monthly fee (৳)") })
          OutlinedTextField(joined, { joined = it }, label = { Text("Start month (year-month)") })
          TextButton({ active = !active }) { Text(if (active) "Active (tap to change)" else "Inactive (tap to change)") }
        }
      },
      confirmButton = { TextButton({
        vm.save(Student(s.id, name.trim(), phone, grade, fee.toLong(), joined, active, subjects.joinToString("|"), address, father, mother),
          slotsFor(s.id, classDays, start, end))
        editing = null
      }, enabled = valid) { Text("Save") } },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

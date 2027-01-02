package com.studymate.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

private val kinds = listOf("Received", "Spent", "Transfer", "Lent", "Got back", "Borrowed", "Repaid")
private val takesOut = listOf("Spent", "Transfer", "Lent", "Repaid")
private val bringsIn = listOf("Received", "Transfer", "Got back", "Borrowed")
private val withPerson = listOf("Lent", "Got back", "Borrowed", "Repaid")

@HiltViewModel
class AccountViewModel @Inject constructor(repo: MoneyRepository, tuition: TuitionRepository) : ViewModel() {
  private val dao = repo.dao
  val accounts = dao.accounts()
  val entries = dao.entries()
  val students = tuition.dao.students()
  val payments = tuition.dao.payments()
  init {
    viewModelScope.launch { dao.seed(listOf("Cash", "Bank", "bKash", "Nagad").map { MoneyAccount(it.lowercase(), it, false, 0) }) }
  }
  fun add(e: Entry) = viewModelScope.launch { dao.add(e) }
  fun remove(e: Entry) = viewModelScope.launch { dao.remove(e.id) }
  fun save(a: MoneyAccount, oldName: String) = viewModelScope.launch {
    dao.save(a)
    if (oldName.isNotEmpty() && oldName != a.name) dao.renamePayments(oldName, a.name)
  }
}

@Composable
fun AccountScreen(vm: AccountViewModel = hiltViewModel()) {
  val accounts by vm.accounts.collectAsState(emptyList())
  val entries by vm.entries.collectAsState(emptyList())
  val students by vm.students.collectAsState(emptyList())
  val payments by vm.payments.collectAsState(emptyList())
  var kind by remember { mutableStateOf("Received") }
  var amount by remember { mutableStateOf("") }
  var from by remember { mutableStateOf("Cash") }
  var to by remember { mutableStateOf("Cash") }
  var category by remember { mutableStateOf("") }
  var person by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  var date by remember { mutableStateOf(LocalDate.now().toString()) }
  var due by remember { mutableStateOf("") }
  var editId by remember { mutableStateOf("") }
  var editing by remember { mutableStateOf<MoneyAccount?>(null) }
  var deleting by remember { mutableStateOf<Entry?>(null) }
  var year by remember { mutableStateOf("") }
  var month by remember { mutableStateOf("") }
  var account by remember { mutableStateOf("") }
  var type by remember { mutableStateOf("") }
  var group by remember { mutableStateOf("") }
  var message by remember { mutableStateOf("") }
  val context = LocalContext.current
  val pad = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)

  val live = entries.filter { !it.deleted }
  fun idOf(name: String) = accounts.firstOrNull { it.name.equals(name, true) }?.id.orEmpty()
  fun nameOf(id: String) = accounts.firstOrNull { it.id == id }?.name.orEmpty()
  // Tuition payments are read from the Tuition records, so they are never counted twice.
  val moves = live.map { Triple(it.fromId, it.toId, it.amount) } + payments.map { Triple("", idOf(it.method), it.amount) }
  val names = students.associate { it.id to it.name }
  // One history row: date, type, amount, account, category, detail, and the entry if it can be deleted.
  val history = (entries.map {
    listOf(it.date, it.type, "${it.amount}", listOf(nameOf(it.fromId), nameOf(it.toId)).filter { n -> n.isNotEmpty() }.joinToString(" > "),
      it.category, listOf(it.person, it.note, if (it.due.isEmpty()) "" else "due ${it.due}", if (it.deleted) "DELETED" else "")
        .filter { n -> n.isNotEmpty() }.joinToString(", ")) to it
  } + payments.map { listOf(it.date, "Tuition", "${it.amount}", it.method, "Tuition", names[it.studentId].orEmpty()) to null })
    .sortedByDescending { it.first[0] }
  val shown = history.filter { (row, _) ->
    (year.isEmpty() || row[0].take(4) == year) && (month.isEmpty() || row[0].substring(5, 7) == month) &&
      (account.isEmpty() || row[3].contains(account, true)) && (type.isEmpty() || row[1] == type) && (group.isEmpty() || row[4] == group)
  }
  fun export(pdf: Boolean, uri: android.net.Uri) {
    val rows = listOf(listOf("Date", "Type", "Amount", "Account", "Category", "Detail")) + shown.map { it.first }
    message = try {
      if (pdf) writeSetPdf(context, uri, "StudyMate transactions", rows.map { it.joinToString(" | ") })
      else context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(csv(rows)) }
      "Report saved"
    } catch (e: Exception) { "Failed: ${e.message}" }
  }
  val saveCsv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { if (it != null) export(false, it) }
  val savePdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { if (it != null) export(true, it) }

  LazyColumn(Modifier.fillMaxSize()) {
    item {
      Column(pad) {
        Text("Total balance: ৳${accounts.sumOf { balance(it.id, moves) }}", style = MaterialTheme.typography.headlineSmall)
        accounts.forEach { a ->
          val now = balance(a.id, moves)
          TextButton({ editing = a }) { Text("${a.name}: ৳$now" + if (a.saving) " of ৳${a.target} saved" else "") }
        }
        TextButton({ editing = MoneyAccount(UUID.randomUUID().toString(), "", false, 0) }) { Text("＋ Account or savings goal") }

        Text("New entry", style = MaterialTheme.typography.titleMedium)
        LazyRow { items(kinds) { FilterChip(kind == it, { kind = it }, { Text(it) }, Modifier.padding(end = 4.dp)) } }
        OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Amount (৳)") })
        if (kind in takesOut) Choice("From", accounts.map { it.name }, from) { from = it }
        if (kind in bringsIn) Choice("To", accounts.map { it.name }, to) { to = it }
        if (kind in withPerson) OutlinedTextField(person, { person = it }, label = { Text("Person") })
        else OutlinedTextField(category, { category = it }, label = { Text("Category") })
        OutlinedTextField(note, { note = it }, label = { Text("Description") })
        DateButton("Date", date) { date = it }
        if (kind == "Lent" || kind == "Borrowed") DateButton("Repay by", due.ifEmpty { date }) { due = it }
        val source = if (kind in takesOut) idOf(from) else ""
        val target = if (kind in bringsIn) idOf(to) else ""
        val value = amount.toLongOrNull() ?: 0L
        val valid = value > 0 && (kind !in takesOut || source.isNotEmpty()) && (kind !in bringsIn || target.isNotEmpty()) &&
          source != target && (kind !in withPerson || person.isNotBlank())
        Button({
          vm.add(Entry(editId.ifEmpty { UUID.randomUUID().toString() }, kind, value, source, target, if (kind in withPerson) "" else category.trim(),
            if (kind in withPerson) person.trim() else "", date, if (kind == "Lent" || kind == "Borrowed") due else "", note.trim()))
          amount = ""; note = ""; due = ""; editId = ""
        }, enabled = valid) { Text(if (editId.isEmpty()) "Save entry" else "Update entry") }
        if (editId.isNotEmpty()) TextButton({ editId = ""; amount = ""; note = ""; due = "" }) { Text("Cancel editing") }

        val people = live.filter { it.type in withPerson }.groupBy { it.person.lowercase() }.values
        people.forEach { list ->
          fun sum(t: String) = list.filter { it.type == t }.sumOf { it.amount }
          val owesMe = sum("Lent") - sum("Got back")
          val iOwe = sum("Borrowed") - sum("Repaid")
          if (owesMe != 0L) Text("${list.first().person} owes you ৳$owesMe")
          if (iOwe != 0L) Text("You owe ${list.first().person} ৳$iOwe")
        }
        students.filter { it.active }.forEach { s ->
          val owed = dueAmount(s.fee, s.joined, YearMonth.now(), payments.filter { it.studentId == s.id }.sumOf { it.amount })
          if (owed > 0) Text("Tuition due from ${s.name}: ৳$owed, " +
            if (payments.any { it.studentId == s.id && it.date.startsWith(YearMonth.now().toString()) }) "partly paid" else "unpaid this month")
        }

        Text("History", style = MaterialTheme.typography.titleMedium)
        LazyRow {
          item {
            Choice("Year", history.map { it.first[0].take(4) }, year) { year = it }
            Choice("Month", (1..12).map { "%02d".format(it) }, month) { month = it }
            Choice("Account", accounts.map { it.name }, account) { account = it }
            Choice("Type", kinds + "Tuition", type) { type = it }
            Choice("Category", history.map { it.first[4] }, group) { group = it }
          }
        }
        Row {
          TextButton({ saveCsv.launch("transactions.csv") }) { Text("CSV / Excel") }
          TextButton({ savePdf.launch("transactions.pdf") }) { Text("PDF") }
        }
        if (message.isNotEmpty()) Text(message)
      }
    }
    items(shown) { (row, entry) ->
      Column(pad) {
        Text("${row[0]}  ${row[1]}  ৳${row[2]}")
        Text("${row[3]}  ${row[4]}  ${row[5]}", style = MaterialTheme.typography.bodySmall)
        if (entry != null && !entry.deleted) Row {
          TextButton({
            editId = entry.id; kind = entry.type; amount = "${entry.amount}"; from = nameOf(entry.fromId); to = nameOf(entry.toId)
            category = entry.category; person = entry.person; note = entry.note; date = entry.date; due = entry.due
            message = "Editing an entry: change it in the form above."
          }) { Text("Edit") }
          TextButton({ deleting = entry }) { Text("Delete") }
        }
        HorizontalDivider()
      }
    }
  }
  deleting?.let { e ->
    AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this entry?") },
      text = { Text("It stops counting but stays in history marked DELETED.") },
      confirmButton = { TextButton({ vm.remove(e); deleting = null }) { Text("Delete") } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
  }
  editing?.let { a ->
    var name by remember(a.id) { mutableStateOf(a.name) }
    var saving by remember(a.id) { mutableStateOf(a.saving) }
    var goal by remember(a.id) { mutableStateOf(if (a.target > 0) "${a.target}" else "") }
    val unique = name.isNotBlank() && accounts.none { it.id != a.id && it.name.equals(name.trim(), true) }
    AlertDialog(onDismissRequest = { editing = null }, title = { Text("Account") },
      text = { Column {
        OutlinedTextField(name, { name = it }, label = { Text("Name") })
        FilterChip(saving, { saving = !saving }, { Text("Savings goal") })
        if (saving) OutlinedTextField(goal, { goal = it.filter(Char::isDigit) }, label = { Text("Target (৳)") })
      } },
      confirmButton = { TextButton({
        vm.save(MoneyAccount(a.id, name.trim(), saving, goal.toLongOrNull() ?: 0L), a.name); editing = null
      }, enabled = unique) { Text("Save") } },
      dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
  }
}

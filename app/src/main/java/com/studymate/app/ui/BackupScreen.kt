package com.studymate.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studymate.app.data.BackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class BackupViewModel @Inject constructor(private val repo: BackupRepository,
  @ApplicationContext private val context: android.content.Context) : ViewModel() {
  var message by mutableStateOf("")
  var busy by mutableStateOf(false)

  fun run(uri: Uri, restoring: Boolean) = viewModelScope.launch {
    busy = true
    message = try {
      withContext(Dispatchers.IO) {
        if (restoring) context.contentResolver.openInputStream(uri)!!.use { repo.restore(it) }
        else context.contentResolver.openOutputStream(uri, "wt")!!.use { repo.write(it) }
      }
      if (restoring) "Restore complete" else "Backup saved"
    } catch (e: Exception) { "Failed: ${e.message}" }
    busy = false
  }
}

@Composable
fun BackupScreen(vm: BackupViewModel = hiltViewModel()) {
  var chosen by remember { mutableStateOf<Uri?>(null) }
  val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let { uri -> vm.run(uri, false) } }
  val load = rememberLauncherForActivityResult(OpenDocument()) { chosen = it }
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text("Your data stays on this phone. To keep a copy in Google Drive, choose Drive when saving the backup.")
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Button({ save.launch("studymate-${LocalDate.now()}.zip") }, enabled = !vm.busy) { Text("Back up") }
    OutlinedButton({ load.launch(arrayOf("*/*")) }, enabled = !vm.busy) { Text("Restore") }
    Text(vm.message)
  }
  chosen?.let { uri ->
    AlertDialog(onDismissRequest = { chosen = null }, title = { Text("Replace all data?") },
      text = { Text("Everything now in the app will be replaced by this backup.") },
      confirmButton = { TextButton({ vm.run(uri, true); chosen = null }) { Text("Restore") } },
      dismissButton = { TextButton({ chosen = null }) { Text("Cancel") } })
  }
}

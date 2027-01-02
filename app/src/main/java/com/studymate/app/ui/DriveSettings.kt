package com.studymate.app.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.Identity
import com.studymate.app.Drive
import com.studymate.app.DriveFile
import kotlinx.coroutines.launch

@Composable
fun DriveSettings() {
  val context: Context = LocalContext.current
  val scope = rememberCoroutineScope()
  val client = remember { Identity.getAuthorizationClient(context) }
  var on by remember { mutableStateOf(Drive.prefs(context).getBoolean("on", false)) }
  var status by remember { mutableStateOf(Drive.prefs(context).getString("status", "No backup yet").orEmpty()) }
  var history by remember { mutableStateOf(emptyList<DriveFile>()) }
  var chosen by remember { mutableStateOf<DriveFile?>(null) }
  var busy by remember { mutableStateOf(false) }
  var action by remember { mutableStateOf("") }

  fun run(token: String) {
    scope.launch {
      busy = true
      try {
        when {
          action == "on" -> { Drive.enable(context, true); on = true; Drive.backup(context, token) }
          action == "backup" -> Drive.backup(context, token)
          action.startsWith("restore:") -> Drive.restore(context, token, action.removePrefix("restore:"))
        }
        history = Drive.list(token)
        status = if (action.startsWith("restore:")) "Restore complete" else Drive.prefs(context).getString("status", "Signed in").orEmpty()
      } catch (e: Exception) { status = "Failed: ${e.message}" }
      busy = false
    }
  }
  val consent = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
    try {
      val token = if (result.resultCode == Activity.RESULT_OK) client.getAuthorizationResultFromIntent(result.data).accessToken else null
      if (token != null) run(token) else status = "Google sign-in was cancelled"
    } catch (e: Exception) { status = "Sign-in failed: ${e.message}" }
  }
  fun start(next: String) {
    action = next
    client.authorize(Drive.request()).addOnSuccessListener { result ->
      val pending = result.pendingIntent
      val token = result.accessToken
      if (result.hasResolution() && pending != null) consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
      else if (token != null) run(token)
    }.addOnFailureListener { status = "Sign-in failed: ${it.message}" }
  }

  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Google Drive backup", style = MaterialTheme.typography.titleMedium)
    Row {
      Switch(on, { want -> if (want) start("on") else { Drive.enable(context, false); on = false } }, enabled = !busy)
      Text("  Automatic (daily and after changes)")
    }
    Text(status)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row {
      Button({ start("backup") }, enabled = !busy) { Text("Back up now") }
      TextButton({ start("list") }, enabled = !busy) { Text("History / Restore") }
    }
    history.forEach { f -> TextButton({ chosen = f }) { Text("${f.name} (${f.size / 1024} KB)") } }
  }
  chosen?.let { f ->
    AlertDialog(onDismissRequest = { chosen = null }, title = { Text("Restore this backup?") },
      text = { Text("${f.name}\nAll data now in the app will be replaced.") },
      confirmButton = { TextButton({ chosen = null; start("restore:${f.id}") }) { Text("Restore") } },
      dismissButton = { TextButton({ chosen = null }) { Text("Cancel") } })
  }
}

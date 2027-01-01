package com.studymate.app.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.settings by preferencesDataStore("settings")
private val themeKey = stringPreferencesKey("theme")

@Composable
fun themeChoice(): String {
  val context = LocalContext.current
  val flow = remember { context.settings.data.map { it[themeKey] ?: "System" } }
  return flow.collectAsState("System").value
}

@Composable
fun ThemeSettings() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val current = themeChoice()
  Column(Modifier.padding(16.dp)) {
    Text("Theme", style = MaterialTheme.typography.titleMedium)
    Row {
      listOf("System", "Light", "Dark").forEach { choice ->
        FilterChip(current == choice, { scope.launch { context.settings.edit { it[themeKey] = choice } } },
          { Text(choice) }, Modifier.padding(end = 8.dp))
      }
    }
  }
}

package com.studymate.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.studymate.app.ui.StudyMateRoot
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp class StudyMateApp : Application() {
  override fun onCreate() {
    super.onCreate()
    kotlin.concurrent.thread { Drive.watch(this) }
  }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent { StudyMateRoot() }
  }
}

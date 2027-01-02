package com.studymate.app

import android.content.Context
import androidx.room.InvalidationTracker
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.studymate.app.data.BackupRepository
import com.studymate.app.data.StudyDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@EntryPoint @InstallIn(SingletonComponent::class)
interface DriveEntry { fun database(): StudyDatabase; fun backup(): BackupRepository }

data class DriveFile(val id: String, val name: String, val size: Long)

object Drive {
  private const val API = "https://www.googleapis.com/drive/v3/files"
  private const val KEEP = 10
  fun request(): AuthorizationRequest = AuthorizationRequest.builder()
    .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
  fun prefs(context: Context) = context.getSharedPreferences("drive", Context.MODE_PRIVATE)
  private fun entry(context: Context) = EntryPointAccessors.fromApplication(context.applicationContext, DriveEntry::class.java)

  private fun open(url: String, token: String, method: String = "GET") = (URL(url).openConnection() as HttpURLConnection).apply {
    requestMethod = method
    setRequestProperty("Authorization", "Bearer $token")
    connectTimeout = 30_000
    readTimeout = 60_000
  }
  private fun HttpURLConnection.check(): HttpURLConnection {
    if (responseCode !in 200..299) throw IOException("Drive error $responseCode: ${errorStream?.bufferedReader()?.readText()?.take(200)}")
    return this
  }
  private fun HttpURLConnection.json() = JSONObject(check().inputStream.bufferedReader().use { it.readText() })
  private fun HttpURLConnection.send(body: JSONObject) = apply {
    doOutput = true
    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
    outputStream.use { it.write(body.toString().toByteArray()) }
  }
  private fun query(q: String) = "$API?q=${URLEncoder.encode(q, "UTF-8")}&orderBy=createdTime%20desc&pageSize=100&fields=files(id,name,size)"
  private fun files(url: String, token: String): List<DriveFile> {
    val list = open(url, token).json().getJSONArray("files")
    return (0 until list.length()).map { list.getJSONObject(it) }.map { DriveFile(it.getString("id"), it.getString("name"), it.optLong("size")) }
  }
  private fun folder(token: String): String =
    files(query("name='StudyMate Backups' and mimeType='application/vnd.google-apps.folder' and trashed=false"), token).firstOrNull()?.id
      ?: open("$API?fields=id", token, "POST")
        .send(JSONObject().put("name", "StudyMate Backups").put("mimeType", "application/vnd.google-apps.folder")).json().getString("id")

  suspend fun list(token: String) = withContext(Dispatchers.IO) { files(query("'${folder(token)}' in parents and trashed=false"), token) }

  suspend fun backup(context: Context, token: String) = withContext(Dispatchers.IO) {
    val file = File.createTempFile("backup", ".zip", context.cacheDir)
    try {
      file.outputStream().use { entry(context).backup().write(it) }
      val parent = folder(token)
      val start = open("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=md5Checksum", token, "POST")
        .send(JSONObject().put("name", "studymate-${LocalDateTime.now().toString().take(16).replace(':', '-')}.zip")
          .put("parents", org.json.JSONArray().put(parent))).check()
      val upload = open(start.getHeaderField("Location"), token, "PUT")
      upload.doOutput = true
      upload.setFixedLengthStreamingMode(file.length())
      file.inputStream().use { input -> upload.outputStream.use { input.copyTo(it) } }
      val digest = MessageDigest.getInstance("MD5")
      file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
      }
      val md5 = digest.digest().joinToString("") { "%02x".format(it) }
      if (upload.json().optString("md5Checksum") != md5) throw IOException("Uploaded file does not match")
      // Retention: only the newest backups are kept.
      list(token).filter { it.name.startsWith("studymate-") }.drop(KEEP).forEach { open("$API/${it.id}", token, "DELETE").check() }
      prefs(context).edit().putString("status", "Last backup: ${LocalDateTime.now().toString().take(16).replace('T', ' ')}").apply()
    } finally { file.delete() }
  }

  suspend fun restore(context: Context, token: String, id: String) = withContext(Dispatchers.IO) {
    open("$API/$id?alt=media", token).check().inputStream.use { entry(context).backup().restore(it) }
  }

  private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  fun enable(context: Context, on: Boolean) {
    prefs(context).edit().putBoolean("on", on).apply()
    val work = WorkManager.getInstance(context)
    if (on) work.enqueueUniquePeriodicWork("drive-daily", ExistingPeriodicWorkPolicy.KEEP,
      PeriodicWorkRequestBuilder<DriveWorker>(1, TimeUnit.DAYS).setConstraints(online).build())
    else { work.cancelUniqueWork("drive-daily"); work.cancelUniqueWork("drive-change") }
  }

  /** Waits for ten quiet minutes after the last change before uploading. */
  fun watch(context: Context) {
    entry(context).database().invalidationTracker.addObserver(object : InvalidationTracker.Observer(arrayOf(
      "notes", "books", "questions", "students", "attendance", "payments", "money", "activities", "exams", "reminders", "schedules")) {
      override fun onInvalidated(tables: Set<String>) {
        if (prefs(context).getBoolean("on", false)) WorkManager.getInstance(context).enqueueUniqueWork("drive-change", ExistingWorkPolicy.REPLACE,
          OneTimeWorkRequestBuilder<DriveWorker>().setInitialDelay(10, TimeUnit.MINUTES).setConstraints(online).build())
      }
    })
  }
}

class DriveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = try {
    val auth = withContext(Dispatchers.IO) { Tasks.await(Identity.getAuthorizationClient(applicationContext).authorize(Drive.request())) }
    val token = auth.accessToken
    if (auth.hasResolution() || token == null) throw IllegalStateException("open Backup and sign in again")
    Drive.backup(applicationContext, token)
    Result.success()
  } catch (e: Exception) {
    Drive.prefs(applicationContext).edit().putString("status", "Backup failed: ${e.message}").apply()
    if (e is IOException && runAttemptCount < 3) Result.retry() else Result.failure()
  }
}

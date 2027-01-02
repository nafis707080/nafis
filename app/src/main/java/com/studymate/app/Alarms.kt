package com.studymate.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.studymate.app.data.Reminder
import com.studymate.app.data.StudyDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@EntryPoint @InstallIn(SingletonComponent::class)
interface AlarmEntry { fun database(): StudyDatabase }

private fun database(context: Context): StudyDatabase =
  EntryPointAccessors.fromApplication(context.applicationContext, AlarmEntry::class.java).database()

private fun alarmIntent(context: Context, id: String) = PendingIntent.getBroadcast(context, id.hashCode(),
  Intent(context, AlarmReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

/** Replaces any earlier alarm for this reminder. */
fun schedule(context: Context, r: Reminder) {
  val manager = context.getSystemService(AlarmManager::class.java)
  val intent = alarmIntent(context, r.id)
  manager.cancel(intent)
  if (r.done || r.remindAt <= System.currentTimeMillis()) return
  if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms())
    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.remindAt, intent)
  else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.remindAt, intent)
}

fun cancelAlarm(context: Context, id: String) =
  context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, id))

class AlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val id = intent.getStringExtra("id") ?: return
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        // Read the saved record, so deleted or completed reminders stay silent.
        val r = database(context).reminders().get(id)
        if (r != null && !r.done) {
          val manager = context.getSystemService(NotificationManager::class.java)
          manager.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
          val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
          val text = if (r.kind == "Exam") "${r.student} ${r.subject}: ${r.examDate} ${r.examTime}" else r.note
          manager.notify(id.hashCode(), NotificationCompat.Builder(context, "reminders")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(r.title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build())
        }
      } finally { pending.finish() }
    }
  }
}

/** Android forgets alarms after a restart or an app update, so set them again. */
class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try { database(context).reminders().all().first().forEach { schedule(context, it) } } finally { pending.finish() }
    }
  }
}

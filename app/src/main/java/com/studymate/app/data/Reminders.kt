package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/** An exam alarm or a plain reminder. The exam fields stay empty for reminders. */
@Entity(tableName = "reminders")
data class Reminder(@PrimaryKey val id: String, val kind: String, val title: String, val note: String, val student: String,
  val className: String, val subject: String, val examDate: String, val examTime: String, val remindAt: Long, val done: Boolean)

@Dao
interface ReminderDao {
  @Query("SELECT * FROM reminders ORDER BY done, remindAt") fun all(): Flow<List<Reminder>>
  @Query("SELECT * FROM reminders WHERE id = :id") suspend fun get(id: String): Reminder?
  @Upsert suspend fun save(r: Reminder)
  @Delete suspend fun delete(r: Reminder)
}

class ReminderRepository @Inject constructor(db: StudyDatabase) { val dao = db.reminders() }

package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notes")
data class Note(@PrimaryKey val id: String, val className: String, val subject: String, val chapter: String,
  val title: String, val body: String, val files: String, val favourite: Boolean, val createdAt: Long, val modifiedAt: Long)

@Dao
interface NoteDao {
  @Query("SELECT * FROM notes ORDER BY className, subject, chapter, title") fun all(): Flow<List<Note>>
  @Upsert suspend fun save(n: Note)
  @Delete suspend fun delete(n: Note)
}

class NoteRepository @Inject constructor(db: StudyDatabase) { val dao = db.notes() }

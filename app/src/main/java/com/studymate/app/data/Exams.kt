package com.studymate.app.data

import androidx.room.*
import androidx.room.withTransaction
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "exams")
data class Exam(@PrimaryKey val id: String, val title: String, val snapshot: String, val answers: String,
  val endAt: Long, val submitted: Boolean, val score: Double, val total: Double)

@Dao
interface ExamDao {
  @Query("SELECT * FROM exams ORDER BY endAt DESC") fun all(): Flow<List<Exam>>
  @Query("SELECT * FROM exams WHERE id = :id") suspend fun get(id: String): Exam?
  @Insert suspend fun insert(e: Exam)
  @Query("UPDATE exams SET answers = :answers WHERE id = :id AND submitted = 0") suspend fun save(id: String, answers: String)
  @Query("UPDATE exams SET answers = :answers, score = :score WHERE id = :id AND submitted = 1") suspend fun mark(id: String, answers: String, score: Double)
  @Query("UPDATE exams SET submitted = 1, score = :score WHERE id = :id AND submitted = 0") suspend fun finish(id: String, score: Double)
}

fun Exam.questions(): List<JSONObject> = JSONArray(snapshot).objects().filterNotNull()

class ExamRepository @Inject constructor(private val db: StudyDatabase) {
  val exams = db.exams().all()
  suspend fun create(e: Exam) = db.exams().insert(e)
  suspend fun save(id: String, answers: String) = db.exams().save(id, answers)
  /** Read, change and write in one transaction so quick edits cannot overwrite each other. */
  suspend fun edit(id: String, marking: Boolean, change: (JSONObject) -> Unit) = db.withTransaction<Unit> {
    val e = db.exams().get(id)
    if (e != null && e.submitted == marking) {
      val a = JSONObject(e.answers)
      change(a)
      if (marking) db.exams().mark(id, a.toString(), totalScore(e.questions(), a)) else db.exams().save(id, a.toString())
    }
  }
  suspend fun submit(id: String) {
    val e = db.exams().get(id) ?: return
    db.exams().finish(id, totalScore(e.questions(), JSONObject(e.answers)))
  }
}

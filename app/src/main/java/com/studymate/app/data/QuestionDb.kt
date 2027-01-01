package com.studymate.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "questions", indices = [Index("externalId")])
data class Question(@PrimaryKey val uid: String, val externalId: String, val type: String, val text: String,
  val className: String, val subject: String, val chapter: String, val board: String, val year: Int,
  val difficulty: String, val marks: Double, val json: String, val createdAt: Long,
  @ColumnInfo(defaultValue = "0") val favourite: Boolean = false)

@Entity(tableName = "question_options", primaryKeys = ["questionId", "position"],
  foreignKeys = [ForeignKey(entity = Question::class, parentColumns = ["uid"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)])
data class QuestionOption(val questionId: String, val position: Int, val label: String, val text: String, val correct: Boolean)

@Entity(tableName = "cq_subparts", primaryKeys = ["questionId", "label"],
  foreignKeys = [ForeignKey(entity = Question::class, parentColumns = ["uid"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)])
data class CqSubpart(val questionId: String, val label: String, val question: String, val marks: Double, val modelAnswer: String)

@Entity(tableName = "import_history")
data class ImportRecord(@PrimaryKey val id: String, val fileName: String, val date: Long,
  val total: Int, val imported: Int, val skipped: Int, val failed: Int)

@Dao
interface QuestionDao {
  @Query("SELECT * FROM questions ORDER BY createdAt DESC") fun all(): Flow<List<Question>>
  @Query("SELECT * FROM import_history ORDER BY date DESC") fun history(): Flow<List<ImportRecord>>
  @Query("SELECT externalId FROM questions WHERE externalId != ''") suspend fun externalIds(): List<String>
  @Insert suspend fun insert(q: Question)
  @Insert suspend fun insertOptions(o: List<QuestionOption>)
  @Insert suspend fun insertSubparts(s: List<CqSubpart>)
  @Insert suspend fun insertRecord(r: ImportRecord)
  @Delete suspend fun delete(q: Question)
  @Update suspend fun update(q: Question)
  @Query("UPDATE questions SET favourite = NOT favourite WHERE uid = :id") suspend fun toggleFavourite(id: String)
}

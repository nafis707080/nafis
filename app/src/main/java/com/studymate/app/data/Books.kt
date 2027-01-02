package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class Book(@PrimaryKey val id: String, val title: String, val className: String, val subject: String,
  val description: String, val file: String, val favourite: Boolean, val addedAt: Long)

@Entity(tableName = "customsubjects")
data class CustomSubject(@PrimaryKey val id: String, val category: String, val name: String)

@Dao
interface BookDao {
  @Query("SELECT * FROM books ORDER BY title") fun books(): Flow<List<Book>>
  @Query("SELECT * FROM customsubjects ORDER BY name") fun subjects(): Flow<List<CustomSubject>>
  @Upsert suspend fun save(b: Book)
  @Delete suspend fun delete(b: Book)
  @Upsert suspend fun saveSubject(s: CustomSubject)
  @Delete suspend fun deleteSubject(s: CustomSubject)
  @Query("UPDATE books SET subject = :newName WHERE subject = :oldName AND className = :category") suspend fun moveBooks(category: String, oldName: String, newName: String)
  @Query("UPDATE notes SET subject = :newName WHERE subject = :oldName AND className = :category") suspend fun moveNotes(category: String, oldName: String, newName: String)
  @Query("UPDATE questions SET subject = :newName WHERE subject = :oldName AND className = :category") suspend fun moveQuestions(category: String, oldName: String, newName: String)
  @Transaction suspend fun rename(old: CustomSubject, newName: String) {
    saveSubject(old.copy(name = newName))
    moveBooks(old.category, old.name, newName); moveNotes(old.category, old.name, newName); moveQuestions(old.category, old.name, newName)
  }
}

class BookRepository @Inject constructor(db: StudyDatabase) { val dao = db.books() }

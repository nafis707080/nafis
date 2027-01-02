package com.studymate.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "classes")
data class SchoolClass(@PrimaryKey val id: String, val name: String, val position: Int)

@Entity(tableName = "subjects", indices = [Index("classId")],
  foreignKeys = [ForeignKey(entity = SchoolClass::class, parentColumns = ["id"], childColumns = ["classId"])])
data class Subject(@PrimaryKey val id: String, val classId: String, val name: String)

@Entity(tableName = "chapters", indices = [Index("subjectId")],
  foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"])])
data class Chapter(@PrimaryKey val id: String, val subjectId: String, val name: String)

@Dao
interface AcademicDao {
  @Query("SELECT * FROM classes ORDER BY position") fun classes(): Flow<List<SchoolClass>>
  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertClasses(items: List<SchoolClass>)
}

@Database(entities = [SchoolClass::class, Subject::class, Chapter::class,
  Question::class, QuestionOption::class, CqSubpart::class, ImportRecord::class, Exam::class,
  Student::class, Attendance::class, Payment::class, Note::class, Schedule::class, MoneyAccount::class, Entry::class, Activity::class, Reminder::class, Book::class, CustomSubject::class], version = 13)
abstract class StudyDatabase : RoomDatabase() { abstract fun academic(): AcademicDao; abstract fun questions(): QuestionDao; abstract fun exams(): ExamDao; abstract fun tuition(): TuitionDao; abstract fun notes(): NoteDao; abstract fun money(): MoneyDao; abstract fun activities(): ActivityDao; abstract fun reminders(): ReminderDao; abstract fun books(): BookDao }

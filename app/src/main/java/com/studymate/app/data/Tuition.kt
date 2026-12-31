package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "students")
data class Student(@PrimaryKey val id: String, val name: String, val phone: String, val className: String,
  val fee: Long, val joined: String, val active: Boolean)

@Entity(tableName = "attendance", primaryKeys = ["studentId", "date"])
data class Attendance(val studentId: String, val date: String, val status: String)

@Entity(tableName = "payments")
data class Payment(@PrimaryKey val id: String, val studentId: String, val amount: Long, val date: String, val method: String)

@Entity(tableName = "schedules")
data class Schedule(@PrimaryKey val id: String, val studentId: String, val day: Int, val startTime: String, val endTime: String)

@Dao
interface TuitionDao {
  @Query("SELECT * FROM schedules ORDER BY startTime") fun schedules(): Flow<List<Schedule>>
  @Insert suspend fun addSlot(s: Schedule)
  @Delete suspend fun removeSlot(s: Schedule)
  @Delete suspend fun removePayment(p: Payment)
  @Query("SELECT * FROM students ORDER BY active DESC, name") fun students(): Flow<List<Student>>
  @Query("SELECT * FROM attendance ORDER BY date DESC") fun attendance(): Flow<List<Attendance>>
  @Query("SELECT * FROM payments ORDER BY date DESC") fun payments(): Flow<List<Payment>>
  @Upsert suspend fun saveStudent(s: Student)
  @Upsert suspend fun mark(a: Attendance)
  @Insert suspend fun pay(p: Payment)
}

class TuitionRepository @Inject constructor(db: StudyDatabase) { val dao = db.tuition() }

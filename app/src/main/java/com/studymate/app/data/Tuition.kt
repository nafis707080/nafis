package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "students")
data class Student(@PrimaryKey val id: String, val name: String, val phone: String, val className: String,
  val fee: Long, val joined: String, val active: Boolean,
  @ColumnInfo(defaultValue = "''") val subjects: String = "",
  @ColumnInfo(defaultValue = "''") val address: String = "",
  @ColumnInfo(defaultValue = "''") val fatherPhone: String = "",
  @ColumnInfo(defaultValue = "''") val motherPhone: String = "")

@Entity(tableName = "attendance", primaryKeys = ["studentId", "date"])
data class Attendance(val studentId: String, val date: String, val status: String,
  @ColumnInfo(defaultValue = "''") val time: String = "",
  @ColumnInfo(defaultValue = "''") val newDate: String = "",
  @ColumnInfo(defaultValue = "''") val newStart: String = "",
  @ColumnInfo(defaultValue = "''") val newEnd: String = "",
  @ColumnInfo(defaultValue = "''") val reason: String = "")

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
  @Query("DELETE FROM students WHERE id = :id") suspend fun removeStudent(id: String)
  @Query("DELETE FROM attendance WHERE studentId = :id") suspend fun removeAttendance(id: String)
  @Query("DELETE FROM payments WHERE studentId = :id") suspend fun removePayments(id: String)
  @Query("DELETE FROM schedules WHERE studentId = :id") suspend fun removeSlots(id: String)
  @Transaction suspend fun deleteStudent(id: String) {
    removeAttendance(id); removePayments(id); removeSlots(id); removeStudent(id)
  }
}

class TuitionRepository @Inject constructor(db: StudyDatabase) { val dao = db.tuition() }

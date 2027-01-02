package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "accounts")
data class MoneyAccount(@PrimaryKey val id: String, val name: String, val saving: Boolean, val target: Long)

@Entity(tableName = "money")
data class Entry(@PrimaryKey val id: String, val type: String, val amount: Long, val fromId: String, val toId: String,
  val category: String, val person: String, val date: String, val due: String, val note: String, val deleted: Boolean = false)

@Dao
interface MoneyDao {
  @Query("SELECT * FROM accounts ORDER BY saving, rowid") fun accounts(): Flow<List<MoneyAccount>>
  @Query("SELECT * FROM money ORDER BY date DESC, rowid DESC") fun entries(): Flow<List<Entry>>
  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(items: List<MoneyAccount>)
  @Upsert suspend fun save(a: MoneyAccount)
  @Upsert suspend fun add(e: Entry)
  @Query("UPDATE money SET deleted = 1 WHERE id = :id") suspend fun remove(id: String)
  @Query("UPDATE payments SET method = :newName WHERE method = :oldName COLLATE NOCASE") suspend fun renamePayments(oldName: String, newName: String)
}

class MoneyRepository @Inject constructor(db: StudyDatabase) { val dao = db.money() }

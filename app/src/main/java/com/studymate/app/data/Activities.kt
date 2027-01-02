package com.studymate.app.data

import androidx.room.*
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "activities")
data class Activity(@PrimaryKey val id: String, val title: String, val startTime: String, val endTime: String,
  val category: String, val note: String, val day: Int, val date: String, val replaces: String)

@Dao
interface ActivityDao {
  @Query("SELECT * FROM activities") fun all(): Flow<List<Activity>>
  @Upsert suspend fun save(items: List<Activity>)
  @Query("DELETE FROM activities WHERE id = :id OR replaces = :id") suspend fun delete(id: String)
}

class ActivityRepository @Inject constructor(db: StudyDatabase) { val dao = db.activities() }

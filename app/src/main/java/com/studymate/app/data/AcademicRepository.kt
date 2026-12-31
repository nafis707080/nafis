package com.studymate.app.data

import android.content.Context
import androidx.room.Room
import dagger.*
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.*

@Module @InstallIn(SingletonComponent::class)
object DatabaseModule {
  @Provides @Singleton fun database(@ApplicationContext c: Context): StudyDatabase =
    Room.databaseBuilder(c, StudyDatabase::class.java, "studymate.db").build()
}

class AcademicRepository @Inject constructor(private val db: StudyDatabase) {
  val classes = db.academic().classes()
  suspend fun seed() = db.academic().insertClasses((1..11).map { SchoolClass("class-$it", "Class $it", it) })
}

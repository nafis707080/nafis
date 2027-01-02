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
    Room.databaseBuilder(c, StudyDatabase::class.java, "studymate.db").addMigrations(object : androidx.room.migration.Migration(2, 3) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS `exams` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `snapshot` TEXT NOT NULL, `answers` TEXT NOT NULL, `endAt` INTEGER NOT NULL, `submitted` INTEGER NOT NULL, `score` REAL NOT NULL, `total` REAL NOT NULL, PRIMARY KEY(`id`))")
    }, object : androidx.room.migration.Migration(3, 4) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `students` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `className` TEXT NOT NULL, `fee` INTEGER NOT NULL, `joined` TEXT NOT NULL, `active` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `attendance` (`studentId` TEXT NOT NULL, `date` TEXT NOT NULL, `status` TEXT NOT NULL, PRIMARY KEY(`studentId`, `date`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `payments` (`id` TEXT NOT NULL, `studentId` TEXT NOT NULL, `amount` INTEGER NOT NULL, `date` TEXT NOT NULL, `method` TEXT NOT NULL, PRIMARY KEY(`id`))")
      }
    }, object : androidx.room.migration.Migration(4, 5) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS `notes` (`id` TEXT NOT NULL, `className` TEXT NOT NULL, `subject` TEXT NOT NULL, `chapter` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `files` TEXT NOT NULL, `favourite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `modifiedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
    }, object : androidx.room.migration.Migration(5, 6) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS `schedules` (`id` TEXT NOT NULL, `studentId` TEXT NOT NULL, `day` INTEGER NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }, object : androidx.room.migration.Migration(6, 7) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) =
        db.execSQL("ALTER TABLE `questions` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0")
    }, object : androidx.room.migration.Migration(7, 8) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `students` ADD COLUMN `subjects` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `attendance` ADD COLUMN `time` TEXT NOT NULL DEFAULT ''")
      }
    }, object : androidx.room.migration.Migration(8, 9) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `students` ADD COLUMN `address` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `students` ADD COLUMN `fatherPhone` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `students` ADD COLUMN `motherPhone` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `attendance` ADD COLUMN `newDate` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `attendance` ADD COLUMN `newStart` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `attendance` ADD COLUMN `newEnd` TEXT NOT NULL DEFAULT ''")
      }
    }, object : androidx.room.migration.Migration(9, 10) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `saving` INTEGER NOT NULL, `target` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `money` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `amount` INTEGER NOT NULL, `fromId` TEXT NOT NULL, `toId` TEXT NOT NULL, `category` TEXT NOT NULL, `person` TEXT NOT NULL, `date` TEXT NOT NULL, `due` TEXT NOT NULL, `note` TEXT NOT NULL, `deleted` INTEGER NOT NULL, PRIMARY KEY(`id`))")
      }
    }, object : androidx.room.migration.Migration(10, 11) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS `activities` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, `category` TEXT NOT NULL, `note` TEXT NOT NULL, `day` INTEGER NOT NULL, `date` TEXT NOT NULL, `replaces` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }, object : androidx.room.migration.Migration(11, 12) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `note` TEXT NOT NULL, `student` TEXT NOT NULL, `className` TEXT NOT NULL, `subject` TEXT NOT NULL, `examDate` TEXT NOT NULL, `examTime` TEXT NOT NULL, `remindAt` INTEGER NOT NULL, `done` INTEGER NOT NULL, PRIMARY KEY(`id`))")
    }, object : androidx.room.migration.Migration(12, 13) {
      override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `books` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `className` TEXT NOT NULL, `subject` TEXT NOT NULL, `description` TEXT NOT NULL, `file` TEXT NOT NULL, `favourite` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `customsubjects` (`id` TEXT NOT NULL, `category` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("ALTER TABLE `attendance` ADD COLUMN `reason` TEXT NOT NULL DEFAULT ''")
      }
    }).build()
}

class AcademicRepository @Inject constructor(private val db: StudyDatabase) {
  val classes = db.academic().classes()
  suspend fun seed() = db.academic().insertClasses((1..11).map { SchoolClass("class-$it", "Class $it", it) })
}

package com.studymate.app.data

import androidx.room.withTransaction
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.json.JSONObject

data class Group(val className: String, val subject: String, val chapter: String)

class ManageRepository @Inject constructor(private val db: StudyDatabase) {
  val groups = combine(db.questions().all(), db.notes().all()) { questions, notes ->
    (questions.map { Group(it.className, it.subject, it.chapter) } + notes.map { Group(it.className, it.subject, it.chapter) })
      .distinct().sortedWith(compareBy({ it.className }, { it.subject }, { it.chapter }))
  }

  /** Moves every question and note of one group to new names. Exams keep their own copies. */
  suspend fun rename(old: Group, new: Group) = db.withTransaction<Unit> {
    db.questions().all().first().filter { Group(it.className, it.subject, it.chapter) == old }.forEach {
      val json = JSONObject(it.json).put("class", new.className).put("subject", new.subject).put("chapter", new.chapter)
      db.questions().update(it.copy(className = new.className, subject = new.subject, chapter = new.chapter, json = json.toString()))
    }
    db.notes().all().first().filter { Group(it.className, it.subject, it.chapter) == old }.forEach {
      db.notes().save(it.copy(className = new.className, subject = new.subject, chapter = new.chapter))
    }
  }
}

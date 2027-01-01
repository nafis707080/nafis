package com.studymate.app.data

import androidx.room.withTransaction
import java.util.UUID
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject

class QuestionRepository @Inject constructor(private val db: StudyDatabase) {
  private val dao = db.questions()
  val questions = dao.all()
  val history = dao.history()

  /** Positions of items whose ID is already saved or repeats earlier in the file. */
  suspend fun duplicates(items: List<Parsed>): Set<Int> {
    val seen = dao.externalIds().toMutableSet()
    return items.indices.filter { items[it].id.isNotEmpty() && !seen.add(items[it].id) }.toSet()
  }

  suspend fun import(file: String, result: ParseResult, skip: Boolean, keep: Set<Int> = emptySet()): ImportRecord = db.withTransaction {
    val seen = dao.externalIds().toMutableSet()
    var imported = 0
    var skipped = 0
    for ((n, p) in result.valid.withIndex()) {
      if (p.id.isNotEmpty() && !seen.add(p.id) && skip && n !in keep) { skipped++; continue }
      insert(p, UUID.randomUUID().toString(), System.currentTimeMillis())
      imported++
    }
    ImportRecord(UUID.randomUUID().toString(), file, System.currentTimeMillis(), result.total, imported, skipped, result.errors.size)
      .also { dao.insertRecord(it) }
  }

  private suspend fun insert(p: Parsed, uid: String, created: Long) {
      val j = p.json
      val source = j.getJSONObject("source")
      dao.insert(Question(uid, p.id, p.type, p.text, j.getString("class"), j.getString("subject"), j.getString("chapter"),
        source.optString("board"), source.optInt("year"), j.getString("difficulty"), j.getDouble("marks"), j.toString(), created))
      if (p.type == "MCQ") dao.insertOptions(j.optJSONArray("options").objects().filterNotNull().mapIndexed { i, o ->
        QuestionOption(uid, i, o.getString("label"), o.getString("text"), o.getBoolean("is_correct")) })
      if (p.type == "CQ") dao.insertSubparts(j.optJSONArray("subparts").objects().filterNotNull().map {
        CqSubpart(uid, it.getString("label"), it.getString("question"), it.getDouble("marks"), it.optString("model_answer")) })
  }

  suspend fun save(p: Parsed, old: Question?) = db.withTransaction {
    if (old != null) dao.delete(old)
    val uid = old?.uid ?: UUID.randomUUID().toString()
    insert(p, uid, old?.createdAt ?: System.currentTimeMillis())
    if (old?.favourite == true) dao.toggleFavourite(uid)
  }

  suspend fun toggleFavourite(q: Question) = dao.toggleFavourite(q.uid)

  suspend fun delete(q: Question) = dao.delete(q)

  fun export(items: List<Question>): String = JSONObject().put("schema_version", "1.0")
    .put("questions", JSONArray(items.map { JSONObject(it.json) })).toString(2)
}

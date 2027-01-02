package com.studymate.app.data

import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.s(key: String) = if (isNull(key)) "" else optString(key).trim()

/** Converts the pasted set format into the app's question list, then validates every item. */
fun parseSet(input: String): ParseResult = try {
    val root = JSONObject(input.trim().removePrefix("```json").removeSuffix("```").trim())
    val groups = root.getJSONObject("questions")
    val unknown = groups.keys().asSequence().map { it.toString() }.filter { it !in listOf("mcq", "cq", "sq") }.toList()
    require(unknown.isEmpty()) { "unknown question type: ${unknown.joinToString()}" }
    val out = JSONArray()
    listOf("mcq", "cq", "sq").forEach { type ->
        groups.optJSONArray(type).objects().forEach { item ->
            val q = JSONObject((item ?: JSONObject()).toString()).put("type", type.uppercase())
            listOf("class", "subject", "chapter").forEach { if (q.s(it).isEmpty()) q.put(it, root.s(it)) }
            val board = q.s("board")
            val year = q.optInt("year")
            if (board.isNotEmpty()) q.put("ownBoard", board)
            if (year > 0) q.put("ownYear", year)
            q.put("source", JSONObject().put("type", "CUSTOM").put("board", board.ifEmpty { root.s("board") })
                .put("year", if (year > 0) year else root.optInt("year")))
            if (!q.has("marks")) q.put("marks", if (type == "sq") 2 else if (type == "cq") 10 else 1)
            if (type == "mcq") q.optJSONObject("options")?.let { map ->
                val answer = q.s("answer")
                require(answer.isEmpty() || map.has(answer)) { "answer \"$answer\" is not one of the options" }
                q.put("options", JSONArray(map.keys().asSequence().map { it.toString() }.toList().sorted().map {
                    JSONObject().put("label", it).put("text", map.getString(it)).put("is_correct", it == answer) }))
            }
            if (type == "sq") q.put("model_answer", q.s("answer"))
            if (type == "cq") {
                if (q.s("stimulus").isEmpty()) q.put("stimulus", q.s("question"))
                q.optJSONArray("subparts").objects().forEachIndexed { i, p ->
                    if (p != null) {
                        if (p.s("label").isEmpty()) p.put("label", listOf("ক", "খ", "গ", "ঘ").getOrElse(i) { "?" })
                        if (!p.has("marks")) p.put("marks", i + 1)
                        if (p.s("model_answer").isEmpty()) p.put("model_answer", p.s("answer"))
                    }
                }
            }
            out.put(q)
        }
    }
    parseQuestions(JSONObject().put("schema_version", "1.0").put("questions", out).toString())
} catch (e: Exception) {
    ParseResult(errors = listOf("JSON rejected: ${e.message}"))
}

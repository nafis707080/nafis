package com.studymate.app.data

import org.json.JSONArray
import org.json.JSONObject

data class Parsed(val id: String, val type: String, val text: String, val json: JSONObject)
data class ParseResult(val valid: List<Parsed> = emptyList(), val errors: List<String> = emptyList(), val total: Int = 0)

fun JSONArray?.objects(): List<JSONObject?> = if (this == null) emptyList() else (0 until length()).map { optJSONObject(it) }
private fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key).trim()
private fun need(ok: Boolean, message: String) { if (!ok) throw IllegalArgumentException(message) }

fun parseQuestions(input: String): ParseResult {
    val root: JSONObject
    val list: List<JSONObject?>
    try {
        root = JSONObject(input.removePrefix("\uFEFF"))
        need(root.str("schema_version") == "1.0", "schema_version must be \"1.0\"")
        list = root.optJSONArray("questions").objects()
        need(list.isNotEmpty(), "\"questions\" is missing or empty")
    } catch (e: Exception) { return ParseResult(errors = listOf("File rejected: ${e.message}")) }

    val defaults = root.optJSONObject("collection") ?: JSONObject()
    val valid = mutableListOf<Parsed>()
    val errors = mutableListOf<String>()
    list.forEachIndexed { index, item ->
        try {
            need(item != null, "not a JSON object")
            val q = JSONObject(item.toString())
            listOf("class", "subject", "chapter").forEach {
                if (q.str(it).isEmpty()) q.put(it, defaults.str(it))
                need(q.str(it).isNotEmpty(), "$it is missing")
            }
            if (q.optJSONObject("source") == null) q.put("source", JSONObject()
                .put("type", defaults.str("source").ifEmpty { "CUSTOM" })
                .put("board", defaults.str("board")).put("year", defaults.optInt("year")))
            val difficulty = q.str("difficulty").uppercase().ifEmpty { "MEDIUM" }
            need(difficulty in listOf("EASY", "MEDIUM", "HARD"), "difficulty must be EASY, MEDIUM or HARD")
            q.put("difficulty", difficulty)
            val type = q.str("type").uppercase()
            q.put("type", type)
            val text = q.str(if (type == "CQ") "stimulus" else "question")
            when (type) {
                "MCQ" -> {
                    val options = q.optJSONArray("options").objects()
                    need(options.size >= 2 && options.all { it != null }, "MCQ needs at least 2 options")
                    need(options.all { it!!.str("label").isNotEmpty() && it.str("text").isNotEmpty() }, "every option needs a label and text")
                    need(options.map { it!!.str("label") }.distinct().size == options.size, "option labels repeat")
                    need(options.all { it!!.opt("is_correct") is Boolean }, "is_correct must be true or false")
                    val correct = options.count { it!!.optBoolean("is_correct") }
                    val mode = q.str("answer_mode").ifEmpty { if (correct > 1) "MULTIPLE" else "SINGLE" }
                    need(correct == 0 || mode == "SINGLE" && correct == 1 || mode == "MULTIPLE" && correct >= 1, "correct answers do not match answer_mode")
                    need(q.optDouble("marks") > 0, "marks must be above 0")
                    need(q.optDouble("negative_marks", 0.0) >= 0, "negative_marks cannot be negative")
                }
                "SQ" -> {
                                        need(q.optDouble("marks") > 0, "marks must be above 0")
                }
                "CQ" -> {
                    val parts = q.optJSONArray("subparts").objects()
                    need(parts.isEmpty() || parts.map { it?.str("label") } == listOf("ক", "খ", "গ", "ঘ"), "CQ needs subparts ক, খ, গ, ঘ in order")
                    need(parts.all { it!!.str("question").isNotEmpty() && it.optDouble("marks") > 0 }, "every subpart needs a question and marks")
                    if (parts.isNotEmpty()) q.put("marks", parts.sumOf { it!!.optDouble("marks") })
                    else need(q.optDouble("marks") > 0, "marks must be above 0")
                }
                else -> need(false, "type must be MCQ, CQ or SQ")
            }
            need(text.isNotEmpty(), "question text is missing")
            valid += Parsed(q.str("id"), type, text, q)
        } catch (e: IllegalArgumentException) {
            errors += "Question ${index + 1} ${item?.str("id").orEmpty()}: ${e.message}"
        }
    }
    return ParseResult(valid, errors, list.size)
}

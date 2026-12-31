package com.studymate.app.data

import org.json.JSONObject

fun correctLabels(q: JSONObject): Set<String> =
    q.optJSONArray("options").objects().filterNotNull().filter { it.optBoolean("is_correct") }.map { it.optString("label") }.toSet()

fun chosenLabels(answers: JSONObject, index: Int): Set<String> {
    val a = answers.optJSONArray("$index") ?: return emptySet()
    return (0 until a.length()).map { a.getString(it) }.toSet()
}

fun grade(questions: List<JSONObject>, answers: JSONObject): Double = questions.indices.sumOf { i ->
    val chosen = chosenLabels(answers, i)
    val q = questions[i]
    when {
        chosen.isEmpty() -> 0.0
        chosen == correctLabels(q) -> q.getDouble("marks")
        else -> -q.optDouble("negative_marks", 0.0)
    }
}.coerceAtLeast(0.0)

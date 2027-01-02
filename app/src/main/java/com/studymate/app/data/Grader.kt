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
        chosen.isEmpty() || correctLabels(q).isEmpty() -> 0.0
        chosen == correctLabels(q) -> q.getDouble("marks")
        else -> -q.optDouble("negative_marks", 0.0)
    }
}.coerceAtLeast(0.0)

data class WrittenPart(val key: String, val prompt: String, val max: Double, val model: String)

fun writtenParts(q: JSONObject, index: Int): List<WrittenPart> = when (q.optString("type")) {
    "SQ" -> listOf(WrittenPart("${index}_0", "Your answer", q.optDouble("marks"), q.optString("model_answer")))
    "CQ" -> if (q.optJSONArray("subparts").objects().isEmpty())
        listOf(WrittenPart("${index}_0", "Your answer", q.optDouble("marks"), q.optString("model_answer")))
    else q.optJSONArray("subparts").objects().filterNotNull().mapIndexed { p, s ->
        WrittenPart("${index}_$p", "${s.optString("label")}) ${s.optString("question")}", s.optDouble("marks"), s.optString("model_answer")) }
    else -> emptyList()
}

private fun parts(questions: List<JSONObject>) = questions.indices.flatMap { writtenParts(questions[it], it) }
fun totalScore(questions: List<JSONObject>, answers: JSONObject) =
    grade(questions, answers) + parts(questions).sumOf { answers.optDouble("m:${it.key}", 0.0) }
fun pending(questions: List<JSONObject>, answers: JSONObject) = parts(questions).any { !answers.has("m:${it.key}") }
fun answered(q: JSONObject, index: Int, answers: JSONObject) =
    chosenLabels(answers, index).isNotEmpty() || writtenParts(q, index).any { answers.optString(it.key).isNotBlank() }

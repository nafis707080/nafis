package com.studymate.app.data

import org.json.JSONObject

/** Gives a question the chosen marks. For CQ the subparts are scaled to add up to it. */
fun applyMarks(q: JSONObject, marks: Double?): JSONObject {
    if (marks == null || marks <= 0) return q
    val parts = q.optJSONArray("subparts").objects().filterNotNull()
    val sum = parts.sumOf { it.optDouble("marks") }
    if (sum > 0) parts.forEach { it.put("marks", it.optDouble("marks") * marks / sum) }
    return q.put("marks", marks)
}

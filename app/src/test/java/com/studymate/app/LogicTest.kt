package com.studymate.app

import com.studymate.app.data.*
import java.io.File
import java.time.YearMonth
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
  private val template = File("src/main/assets/template.json").readText()

  @Test fun importsMixedTemplate() {
    val result = parseQuestions(template)
    assertEquals(3, result.valid.size)
    assertTrue(result.errors.isEmpty())
  }

  @Test fun rejectsMalformedFile() = assertEquals(1, parseQuestions("{oops").errors.size)

  @Test fun gradesMultipleAnswers() {
    val q = JSONObject("""{"marks":2,"options":[{"label":"A","is_correct":true},{"label":"B","is_correct":true}]}""")
    assertEquals(2.0, grade(listOf(q), JSONObject("""{"0":["B","A"]}""")), 0.0)
    assertEquals(0.0, grade(listOf(q), JSONObject("""{"0":["A"]}""")), 0.0)
  }

  @Test fun countsDue() = assertEquals(1000L, dueAmount(3000, "2026-12", YearMonth.parse("2026-12"), 2000))
}

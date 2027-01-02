package com.studymate.app.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject

// Parents come before children, so inserts respect foreign keys.
private val TABLES = listOf("classes", "subjects", "chapters", "questions", "question_options", "cq_subparts",
    "import_history", "exams", "students", "attendance", "payments", "notes", "schedules", "accounts", "money", "activities", "reminders", "books", "customsubjects")
private const val SCHEMA = 13
private val ADDED = mapOf("notes" to 5, "schedules" to 6, "accounts" to 10, "money" to 10, "activities" to 11, "reminders" to 12, "books" to 13, "customsubjects" to 13)
private val FILE_ENTRY = Regex("attachments/[A-Za-z0-9-]+(\\.[a-z0-9]+)?")

class BackupRepository @Inject constructor(private val db: StudyDatabase,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context) {
    suspend fun write(out: OutputStream) {
        val tables = JSONObject()
        db.withTransaction {
            TABLES.forEach { name ->
                val rows = JSONArray()
                db.openHelper.writableDatabase.query("SELECT * FROM `$name`").use { c ->
                    while (c.moveToNext()) {
                        val row = JSONObject()
                        for (i in 0 until c.columnCount) row.put(c.getColumnName(i), when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                            else -> c.getString(i)
                        })
                        rows.put(row)
                    }
                }
                tables.put(name, rows)
            }
        }
        val root = JSONObject().put("app", "StudyMate").put("schema", SCHEMA).put("tables", tables)
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry("data.json"))
            it.write(root.toString().toByteArray())
            it.closeEntry()
            java.io.File(context.filesDir, "attachments").listFiles()?.forEach { file ->
                it.putNextEntry(ZipEntry("attachments/${file.name}"))
                file.inputStream().use { source -> source.copyTo(it) }
                it.closeEntry()
            }
        }
    }

    suspend fun restore(input: InputStream) {
        val temp = java.io.File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var text = ""
        ZipInputStream(input).use {
            require(it.nextEntry?.name == "data.json") { "This is not a StudyMate backup" }
            text = it.readBytes().decodeToString()
            while (true) {
                val entry = it.nextEntry ?: break
                require(FILE_ENTRY.matches(entry.name)) { "Unexpected file in backup" }
                java.io.File(temp, entry.name.substringAfter('/')).outputStream().use { target -> it.copyTo(target) }
            }
        }
        val root = JSONObject(text)
        require(root.optString("app") == "StudyMate" && root.optInt("schema") in 4..SCHEMA) { "Backup is from a different version" }
        val tables = root.getJSONObject("tables")
        val data = TABLES.associateWith {
            if (root.getInt("schema") < (ADDED[it] ?: 4)) JSONArray() else tables.getJSONArray(it) }
        // Any failure inside the transaction keeps the existing data.
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            TABLES.reversed().forEach { sql.execSQL("DELETE FROM `$it`") }
            data.forEach { (name, rows) ->
                rows.objects().forEach { row ->
                    val values = ContentValues()
                    row!!.keys().forEach { key ->
                        require(key.all { ch -> ch.isLetter() }) { "Invalid column in backup" }
                        when (val v = row.get(key)) {
                            JSONObject.NULL -> values.putNull(key)
                            is Int -> values.put(key, v.toLong())
                            is Long -> values.put(key, v)
                            is Number -> values.put(key, v.toDouble())
                            else -> values.put(key, v.toString())
                        }
                    }
                    sql.insert(name, SQLiteDatabase.CONFLICT_ABORT, values)
                }
            }
        }
        temp.copyRecursively(java.io.File(context.filesDir, "attachments"), overwrite = true)
        temp.deleteRecursively()
    }
}

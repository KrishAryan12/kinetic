package dev.kinetic.local

import android.content.ContentValues
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Export and backup v1. Every table of the local database is dumped generically, so new tables are always included.
 * - Export: a zip with one CSV per table plus everything as one JSON file. Readable by anyone who has the file.
 * - Backup: the same JSON, gzip-free, encrypted with your passphrase: PBKDF2-HMAC-SHA256 (310,000 iterations,
 *   16-byte salt) → AES-256-GCM (12-byte nonce). File layout: "KNTB1" | salt | nonce | ciphertext.
 * Restore replaces every table's rows inside one transaction; a wrong passphrase fails before anything changes.
 */
object Backup {
    const val VERSION = 1
    private val MAGIC = "KNTB1".toByteArray()
    const val ITERATIONS = 310_000
    /**
     * Not exported: Room/SQLite bookkeeping, and raw_payload, a cache of whole API responses (megabytes per row) that
     * the next sync rebuilds. Every normalised record is still exported. Restore leaves these tables untouched.
     */
    private val skip = setOf("room_master_table", "android_metadata", "sqlite_sequence", "raw_payload")

    fun tables(db: SupportSQLiteDatabase): List<String> = db.query("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").use { c ->
        buildList { while (c.moveToNext()) c.getString(0).takeIf { it !in skip && !it.startsWith("sqlite_") }?.let(::add) }
    }

    private fun value(c: Cursor, i: Int): kotlinx.serialization.json.JsonElement = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull
        Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
        Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
        Cursor.FIELD_TYPE_BLOB -> JsonPrimitive(java.util.Base64.getEncoder().encodeToString(c.getBlob(i)))
        else -> JsonPrimitive(c.getString(i))
    }

    /** Whole database as JSON: {format, dbVersion, exportedMs, tables: {name: [rows]}}. */
    fun dump(db: SupportSQLiteDatabase, nowMs: Long): JsonObject = buildJsonObject {
        put("format", "kinetic-export"); put("formatVersion", VERSION); put("dbVersion", db.version); put("exportedMs", nowMs)
        put("tables", buildJsonObject {
            tables(db).forEach { t ->
                put(t, buildJsonArray {
                    db.query("SELECT * FROM `$t`").use { c ->
                        while (c.moveToNext()) add(buildJsonObject { for (i in 0 until c.columnCount) put(c.getColumnName(i), value(c, i)) })
                    }
                })
            }
        })
    }

    fun csvCell(e: kotlinx.serialization.json.JsonElement): String {
        if (e is JsonNull) return ""
        val s = e.jsonPrimitive.content
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** Zip: README.txt, kinetic.json, and <table>.csv for each table (header row = column names). */
    fun writeExport(dump: JsonObject, out: OutputStream) {
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("README.txt"))
            z.write(("Kinetic export (format v$VERSION, database v${dump["dbVersion"]}).\n" +
                "Times are epoch milliseconds (UTC); local days are epoch days. Units follow docs/METRICS.md in the source.\n" +
                "This file is NOT encrypted. Anyone with it can read your health data.\n").toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("kinetic.json")); z.write(Json.encodeToString(JsonObject.serializer(), dump).toByteArray()); z.closeEntry()
            dump["tables"]!!.jsonObject.forEach { (t, rows) ->
                val list = rows.jsonArray.map { it.jsonObject }
                val cols = list.flatMap { it.keys }.distinct()
                z.putNextEntry(ZipEntry("$t.csv"))
                val sb = StringBuilder(cols.joinToString(",")).append('\n')
                list.forEach { r -> sb.append(cols.joinToString(",") { c -> csvCell(r[c] ?: JsonNull) }).append('\n') }
                z.write(sb.toString().toByteArray()); z.closeEntry()
            }
        }
    }

    private fun key(pass: CharArray, salt: ByteArray, iterations: Int = ITERATIONS) =
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass, salt, iterations, 256)).encoded, "AES")

    fun encrypt(plain: ByteArray, pass: CharArray, iterations: Int = ITERATIONS, rnd: SecureRandom = SecureRandom()): ByteArray {
        require(pass.size >= 8) { "Use a passphrase of at least 8 characters." }
        val salt = ByteArray(16).also(rnd::nextBytes); val nonce = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(pass, salt, iterations), GCMParameterSpec(128, nonce)) }
        c.updateAAD(MAGIC)
        val itBytes = java.nio.ByteBuffer.allocate(4).putInt(iterations).array()
        return MAGIC + itBytes + salt + nonce + c.doFinal(plain)
    }

    class WrongPassphrase : Exception("Wrong passphrase, or the file isn't a Kinetic backup.")

    fun decrypt(file: ByteArray, pass: CharArray): ByteArray {
        if (file.size < MAGIC.size + 4 + 28 + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw WrongPassphrase()
        var o = MAGIC.size
        val iterations = java.nio.ByteBuffer.wrap(file, o, 4).int; o += 4
        if (iterations !in 10_000..5_000_000) throw WrongPassphrase()
        val salt = file.copyOfRange(o, o + 16); o += 16
        val nonce = file.copyOfRange(o, o + 12); o += 12
        return runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(pass, salt, iterations), GCMParameterSpec(128, nonce)); updateAAD(MAGIC) }
                .doFinal(file, o, file.size - o)
        }.getOrElse { throw WrongPassphrase() }
    }

    fun backupBytes(db: SupportSQLiteDatabase, pass: CharArray, nowMs: Long, iterations: Int = ITERATIONS): ByteArray =
        encrypt(Json.encodeToString(JsonObject.serializer(), dump(db, nowMs)).toByteArray(), pass, iterations)

    data class RestoreReport(val tables: Int, val rows: Int, val skippedTables: List<String>)

    /** Replaces all rows. Backups from a newer database version are refused; older ones restore matching columns. */
    fun restore(db: SupportSQLiteDatabase, json: ByteArray): RestoreReport {
        val root = Json.parseToJsonElement(String(json)).jsonObject
        require(root["format"]?.jsonPrimitive?.contentOrNull == "kinetic-export") { "Not a Kinetic backup." }
        val from = root["dbVersion"]!!.jsonPrimitive.int
        require(from <= db.version) { "This backup comes from a newer Kinetic (database v$from). Update the app first." }
        val present = tables(db).toSet()
        val data = root["tables"]!!.jsonObject
        var rows = 0; val skipped = mutableListOf<String>()
        db.beginTransaction()
        try {
            present.forEach { db.execSQL("DELETE FROM `$it`") }
            data.forEach { (t, arr) ->
                if (t !in present) { skipped += t; return@forEach }
                val cols = db.query("PRAGMA table_info(`$t`)").use { c -> buildSet { while (c.moveToNext()) add(c.getString(1)) } }
                arr.jsonArray.forEach { r ->
                    val cv = ContentValues()
                    r.jsonObject.forEach { (k, v) ->
                        if (k !in cols) return@forEach
                        when {
                            v is JsonNull -> cv.putNull(k)
                            v.jsonPrimitive.isString -> cv.put(k, v.jsonPrimitive.content)
                            v.jsonPrimitive.longOrNull != null -> cv.put(k, v.jsonPrimitive.longOrNull)
                            v.jsonPrimitive.doubleOrNull != null -> cv.put(k, v.jsonPrimitive.doubleOrNull)
                            v.jsonPrimitive.booleanOrNull != null -> cv.put(k, if (v.jsonPrimitive.booleanOrNull!!) 1 else 0)
                        }
                    }
                    db.insert(t, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv); rows++
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return RestoreReport(data.size - skipped.size, rows, skipped)
    }

    fun exportBytes(db: SupportSQLiteDatabase, nowMs: Long): ByteArray = ByteArrayOutputStream().also { writeExport(dump(db, nowMs), it) }.toByteArray()

    fun unzipNames(bytes: ByteArray): List<String> = ZipInputStream(bytes.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }
}

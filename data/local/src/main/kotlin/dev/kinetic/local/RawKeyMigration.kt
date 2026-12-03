package dev.kinetic.local

import android.content.Context
import android.util.Log
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File

/**
 * Moves an encrypted database from a derived key to a raw key, so opening it skips PBKDF2 (about 1.7 s on a phone).
 *
 * The passphrase is already 32 random bytes from SecureRandom, so running it through PBKDF2 adds no strength: the raw
 * key is those same 256 bits. Encryption (AES-256, per-page HMAC) is unchanged.
 *
 * Safety, in order:
 * 1. The old file is never modified. Its WAL is checkpointed first so it is complete on its own.
 * 2. The data is copied with `sqlcipher_export` into a temporary file under the raw key.
 * 3. The copy is checked: `quick_check`, the schema version, and the row count of every table must match.
 * 4. Only then: old file → `<name>.pre-rawkey` (kept as a backup), copy → `<name>`.
 * 5. The backup is deleted on a later launch, after the raw-key database has opened through Room.
 * Any failure or crash before step 4 leaves the old file in place and the app keeps using the old key. A crash between
 * the two renames is repaired on the next launch by putting the backup back.
 */
internal object RawKeyMigration {
    private const val TAG = "Kinetic"
    private const val BACKUP = ".pre-rawkey"
    private const val TMP = ".rawkey-tmp"

    /** Backups created in this process; they are not deleted until a later launch. */
    private val createdNow = mutableSetOf<String>()

    fun rawKey(pass: ByteArray): ByteArray =
        ("x'" + pass.joinToString("") { "%02X".format(it) } + "'").toByteArray(Charsets.US_ASCII)

    /** The key bytes to open [name] with: the raw key when the file uses (or was just moved to) it, else [pass]. */
    fun keyFor(context: Context, name: String, pass: ByteArray): ByteArray {
        val db = context.getDatabasePath(name)
        val backup = File(db.path + BACKUP)
        val raw = rawKey(pass)

        // A crash between the two renames: the database is missing but the backup is complete.
        if (!db.exists() && backup.exists()) {
            Log.w(TAG, "rawkey: restoring $name from backup after an interrupted swap")
            sidecars(db).forEach { it.delete() }
            if (!backup.renameTo(db)) return pass
        }
        deleteTmp(db)
        if (!db.exists()) return raw // New database: created with the raw key from the start.
        if (opens(db, raw)) return raw
        if (!opens(db, pass)) return pass // Neither key opens it; leave it exactly as it is.

        return runCatching { migrate(db, backup, pass, raw); raw }.getOrElse { e ->
            Log.e(TAG, "rawkey: migration of $name failed, keeping the derived key", e)
            deleteTmp(db)
            pass
        }
    }

    /** Called after Room opened [name] with the raw key. Deletes the backup if it is from an earlier launch. */
    fun openedWithRawKey(context: Context, name: String) {
        val backup = File(context.getDatabasePath(name).path + BACKUP)
        if (backup.exists() && backup.path !in createdNow) {
            backup.delete()
            sidecars(backup).forEach { it.delete() }
            Log.i(TAG, "rawkey: removed the pre-migration backup of $name")
        }
    }

    private fun migrate(db: File, backup: File, pass: ByteArray, raw: ByteArray) {
        val t0 = System.currentTimeMillis()
        check(db.exists())
        val tmp = File(db.path + TMP)
        // Space for a full copy plus a margin.
        val need = db.length() + File(db.path + "-wal").length() + 64L * 1024 * 1024
        check(db.parentFile!!.usableSpace > need) { "not enough free space for a copy" }

        val counts: Map<String, Long>
        val version: Int
        // CREATE so ATTACH may create the copy (attached files inherit the open flags); [db] itself already exists.
        val src = SQLiteDatabase.openDatabase(db.path, pass.copyOf(), null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null, null)
        try {
            src.rawExecSQL("PRAGMA wal_checkpoint(TRUNCATE)")
            version = src.version
            counts = tableCounts(src)
            src.execSQL("ATTACH DATABASE ? AS rawkey KEY ?", arrayOf<Any>(tmp.path, String(raw, Charsets.US_ASCII)))
            src.rawExecSQL("SELECT sqlcipher_export('rawkey')")
            src.execSQL("PRAGMA rawkey.user_version = $version")
            src.execSQL("DETACH DATABASE rawkey")
        } finally {
            src.close()
        }
        val tExport = System.currentTimeMillis()
        val wal = File(db.path + "-wal")
        check(!wal.exists() || wal.length() == 0L) { "WAL not empty after checkpoint" }

        // Verify the copy through a fresh connection with the raw key.
        val copy = SQLiteDatabase.openDatabase(tmp.path, raw.copyOf(), null, SQLiteDatabase.OPEN_READWRITE, null, null)
        try {
            val ok = copy.rawQuery("PRAGMA quick_check", null).use { c -> c.moveToFirst() && c.getString(0) == "ok" }
            check(ok) { "quick_check failed on the copy" }
            check(copy.version == version) { "schema version ${copy.version} != $version" }
            val copied = tableCounts(copy)
            check(copied == counts) { "row counts differ: $counts vs $copied" }
        } finally {
            copy.close()
        }
        sidecars(tmp).forEach { it.delete() }
        val tVerify = System.currentTimeMillis()

        // Swap. The old file becomes the backup; it is complete because its WAL was checkpointed.
        sidecars(db).forEach { it.delete() }
        sidecars(backup).forEach { it.delete() }
        backup.delete()
        check(db.renameTo(backup)) { "could not move the old database aside" }
        createdNow += backup.path
        if (!tmp.renameTo(db)) {
            backup.renameTo(db)
            error("could not move the copy into place")
        }
        Log.i(TAG, "rawkey: copy ${tExport - t0} ms, verify ${tVerify - tExport} ms")
        Log.i(TAG, "rawkey: migrated ${db.name} (${counts.values.sum()} rows, ${counts.size} tables) in ${System.currentTimeMillis() - t0} ms")
    }

    private fun tableCounts(db: SQLiteDatabase): Map<String, Long> {
        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        return tables.associateWith { t -> db.rawQuery("SELECT count(*) FROM `$t`", null).use { c -> c.moveToFirst(); c.getLong(0) } }
    }

    private fun opens(db: File, key: ByteArray): Boolean = runCatching {
        SQLiteDatabase.openDatabase(db.path, key.copyOf(), null, SQLiteDatabase.OPEN_READWRITE, null, null).use { d ->
            d.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
        }
    }.getOrDefault(false)

    private fun deleteTmp(db: File) {
        val tmp = File(db.path + TMP)
        tmp.delete(); sidecars(tmp).forEach { it.delete() }
    }

    private fun sidecars(f: File) = listOf("-wal", "-shm", "-journal").map { File(f.path + it) }
}

package dev.kinetic.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Database(
    entities = [
        SampleEntity::class, MinuteAggEntity::class, SessionEntity::class, DailyEntity::class,
        SyncStateEntity::class, RawPayloadEntity::class, SyncRunEntity::class,
        LogEntity::class, SessionNoteEntity::class, TagEntity::class, TagMarkEntity::class, CalendarRuleEntity::class,
        MealItemEntity::class, SavedDishEntity::class, MealPhotoEntity::class,
        ExperimentEntity::class, ExperimentDayEntity::class, TrackEntity::class, TripEntity::class, TripLegEntity::class,
    ],
    version = 7,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7)],
)
abstract class KineticDatabase : RoomDatabase() {
    abstract fun dao(): KineticDao

    companion object {
        const val NAME = "kinetic.db"
        const val FAKE_NAME = "kinetic-fake.db"

        /**
         * Opens the SQLCipher-encrypted database. The passphrase is random and wrapped by an Android Keystore key.
         * Fake-data mode uses a separate file so generated data can never mix with real data.
         */
        fun open(context: Context, fake: Boolean = false): KineticDatabase {
            val t0 = System.currentTimeMillis()
            System.loadLibrary("sqlcipher")
            val name = if (fake) FAKE_NAME else NAME
            val pass = DatabaseKey(context).passphrase()
            val t1 = System.currentTimeMillis()
            // Raw key (no PBKDF2) once the file has been moved over; see RawKeyMigration.
            val key = RawKeyMigration.keyFor(context, name, pass)
            val rawKey = key.size != pass.size
            val t2 = System.currentTimeMillis()
            val db = Room.databaseBuilder(context, KineticDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
            // Open now (key derivation, migrations) so the cost is measured here, not hidden in the first query.
            db.openHelper.writableDatabase
            if (rawKey) RawKeyMigration.openedWithRawKey(context, name)
            android.util.Log.i("Kinetic", "db open: key ${t1 - t0} ms, check ${t2 - t1} ms, open ${System.currentTimeMillis() - t2} ms, raw=$rawKey")
            return db
        }
    }
}

/**
 * 32 random bytes used as the SQLCipher passphrase, stored only in encrypted form (AES-256-GCM, Keystore key that
 * never leaves secure hardware) in no-backup storage. Losing the Keystore key means the local cache is rebuilt from
 * Google Health; that is acceptable because Google Health is the system of record.
 */
class DatabaseKey(private val context: Context) {
    private val file get() = File(context.noBackupFilesDir, "db.key")

    fun passphrase(): ByteArray {
        if (file.exists()) {
            // Retry once: a Keystore hiccup must never cost the database.
            repeat(2) { attempt ->
                runCatching { return unwrap(file.readBytes()) }
                if (attempt == 0) Thread.sleep(300)
            }
            // Keystore key really lost (e.g. device restore). Set the old files aside instead of deleting them and
            // start a fresh encrypted cache; health data comes back from Google Health.
            val stamp = System.currentTimeMillis()
            file.renameTo(File(file.path + ".unreadable-$stamp"))
            listOf(KineticDatabase.NAME, KineticDatabase.FAKE_NAME).forEach { n ->
                val db = context.getDatabasePath(n)
                listOf("", "-wal", "-shm", ".pre-rawkey").map { File(db.path + it) }.filter { it.exists() }
                    .forEach { it.renameTo(File(it.path + ".unreadable-$stamp")) }
            }
        }
        val pass = ByteArray(32).also { SecureRandom().nextBytes(it) }
        file.writeBytes(wrap(pass))
        return pass
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    private fun wrap(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(plain)
    }

    private fun unwrap(blob: ByteArray): ByteArray {
        val ivLen = blob[0].toInt()
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        return c.doFinal(blob.copyOfRange(1 + ivLen, blob.size))
    }

    companion object { private const val ALIAS = "kinetic_db_key" }
}

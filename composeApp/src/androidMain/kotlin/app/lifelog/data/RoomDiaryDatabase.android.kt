package app.lifelog.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood
import kotlinx.datetime.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Entity(tableName = "diary_entry")
data class RoomDiaryEntry(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    val mood: String?,
    @ColumnInfo(name = "tags") val encodedTags: String,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean
)

@Entity(tableName = "feature_record")
data class RoomFeatureRecord(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "feature_key") val featureKey: String,
    val title: String,
    val body: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "target_date") val targetDate: String?,
    val status: String,
    @ColumnInfo(name = "tags") val encodedTags: String
)

@Entity(tableName = "app_setting")
data class RoomAppSetting(
    @PrimaryKey @ColumnInfo(name = "setting_key") val key: String,
    @ColumnInfo(name = "setting_value") val value: String
)

@Entity(tableName = "media_attachment", indices = [androidx.room.Index("diary_entry_id")])
data class RoomMediaAttachment(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "diary_entry_id") val diaryEntryId: String,
    @ColumnInfo(name = "metadata_ciphertext") val metadataCiphertext: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: String
)

@Dao
interface RoomDiaryDao {
    @Query("SELECT * FROM diary_entry ORDER BY created_at DESC")
    suspend fun listEntries(): List<RoomDiaryEntry>

    @Upsert
    suspend fun saveEntry(entry: RoomDiaryEntry)

    @Query("DELETE FROM diary_entry WHERE id = :id")
    suspend fun deleteEntry(id: String)

    @Query("SELECT * FROM feature_record ORDER BY created_at DESC")
    suspend fun listFeatureRecords(): List<RoomFeatureRecord>

    @Query("SELECT * FROM feature_record WHERE feature_key = :feature ORDER BY created_at DESC")
    suspend fun listFeatureRecords(feature: String): List<RoomFeatureRecord>

    @Upsert
    suspend fun saveFeatureRecord(record: RoomFeatureRecord)

    @Query("DELETE FROM feature_record WHERE id = :id")
    suspend fun deleteFeatureRecord(id: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttachment(attachment: RoomMediaAttachment)

    @Query("SELECT * FROM media_attachment WHERE diary_entry_id = :entryId ORDER BY created_at DESC")
    suspend fun listAttachments(entryId: String): List<RoomMediaAttachment>

    @Query("SELECT * FROM media_attachment ORDER BY created_at ASC")
    suspend fun listAllAttachments(): List<RoomMediaAttachment>

    @Query("SELECT * FROM media_attachment WHERE id = :id LIMIT 1")
    suspend fun findAttachment(id: String): RoomMediaAttachment?

    @Query("DELETE FROM media_attachment WHERE id = :id")
    suspend fun deleteAttachment(id: String)

    @Query("DELETE FROM media_attachment WHERE diary_entry_id = :entryId")
    suspend fun deleteAttachmentsForEntry(entryId: String)

    @Query("SELECT * FROM app_setting")
    suspend fun listSettings(): List<RoomAppSetting>

    @Upsert
    suspend fun saveSetting(setting: RoomAppSetting)
}

@Database(
    entities = [RoomDiaryEntry::class, RoomFeatureRecord::class, RoomAppSetting::class, RoomMediaAttachment::class],
    version = 2,
    exportSchema = true
)
abstract class LifelogRoomDatabase : RoomDatabase() {
    abstract fun diaryDao(): RoomDiaryDao
}

private object RoomTagCodec {
    fun encode(tags: List<String>): String = tags.joinToString(",") {
        it.replace("\\", "\\\\").replace(",", "\\,")
    }

    fun decode(value: String): List<String> {
        if (value.isEmpty()) return emptyList()
        val output = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        value.forEach { char ->
            when {
                escaped -> { current.append(char); escaped = false }
                char == '\\' -> escaped = true
                char == ',' -> { output += current.toString(); current.clear() }
                else -> current.append(char)
            }
        }
        if (escaped) current.append('\\')
        output += current.toString()
        return output
    }
}

private class AndroidRoomDiaryRepository(
    private val database: LifelogRoomDatabase,
    private val appContext: Context
) : ManagedDiaryRepository {
    override val storageEngine: String = "Android Room · lifelog-room.db"
    private val dao = database.diaryDao()

    /** Import the previous Android SQLDelight database once without deleting its file. */
    override suspend fun initialize() {
        if (readSettings()[LEGACY_IMPORT_MARKER] == "complete") return
        withContext(Dispatchers.IO) {
            val legacyFile = appContext.getDatabasePath(LEGACY_DATABASE_NAME)
            if (!legacyFile.isFile) {
                writeSetting(LEGACY_IMPORT_MARKER, "complete")
                return@withContext
            }
            val legacy = SQLiteDatabase.openDatabase(legacyFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val oldEntries = readLegacyEntries(legacy)
                val oldFeatures = readLegacyFeatures(legacy)
                val oldSettings = readLegacySettings(legacy)
                database.withTransaction {
                    oldEntries.forEach { dao.saveEntry(it) }
                    oldFeatures.forEach { dao.saveFeatureRecord(it) }
                    oldSettings.forEach { dao.saveSetting(it) }
                    dao.saveSetting(RoomAppSetting(LEGACY_IMPORT_MARKER, "complete"))
                }
            } finally {
                legacy.close()
            }
        }
    }

    private fun readLegacyEntries(legacy: SQLiteDatabase): List<RoomDiaryEntry> =
        legacy.rawQuery("SELECT id, title, body, created_at, mood, tags, is_favorite FROM diary_entry", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(RoomDiaryEntry(
                    id = cursor.getString(0), title = cursor.getString(1), body = cursor.getString(2),
                    createdAt = cursor.getString(3), mood = if (cursor.isNull(4)) null else cursor.getString(4),
                    encodedTags = cursor.getString(5), isFavorite = cursor.getLong(6) != 0L
                ))
            }
        }

    private fun readLegacyFeatures(legacy: SQLiteDatabase): List<RoomFeatureRecord> = try {
        legacy.rawQuery("SELECT id, feature_key, title, body, created_at, target_date, status, tags FROM feature_record", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(RoomFeatureRecord(
                    id = cursor.getString(0), featureKey = cursor.getString(1), title = cursor.getString(2),
                    body = cursor.getString(3), createdAt = cursor.getString(4),
                    targetDate = if (cursor.isNull(5)) null else cursor.getString(5),
                    status = cursor.getString(6), encodedTags = cursor.getString(7)
                ))
            }
        }
    } catch (_: SQLiteException) { emptyList() }

    private fun readLegacySettings(legacy: SQLiteDatabase): List<RoomAppSetting> = try {
        legacy.rawQuery("SELECT setting_key, setting_value FROM app_setting", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(RoomAppSetting(cursor.getString(0), cursor.getString(1))) }
        }
    } catch (_: SQLiteException) { emptyList() }

    override suspend fun listEntries(): List<DiaryEntry> = dao.listEntries().map {
        DiaryEntry(
            id = it.id,
            title = it.title,
            body = it.body,
            createdAt = Instant.parse(it.createdAt),
            mood = it.mood?.let(Mood::valueOf),
            tags = RoomTagCodec.decode(it.encodedTags),
            isFavorite = it.isFavorite
        )
    }

    override suspend fun saveEntry(entry: DiaryEntry) {
        dao.saveEntry(
            RoomDiaryEntry(
                id = entry.id,
                title = entry.title,
                body = entry.body,
                createdAt = entry.createdAt.toString(),
                mood = entry.mood?.name,
                encodedTags = RoomTagCodec.encode(entry.tags),
                isFavorite = entry.isFavorite
            )
        )
    }

    override suspend fun deleteEntry(id: String) = dao.deleteEntry(id)

    override suspend fun readSettings(): Map<String, String> =
        dao.listSettings().associate { it.key to it.value }

    override suspend fun writeSetting(key: String, value: String) {
        require(key.isNotBlank()) { "Setting key must not be blank." }
        dao.saveSetting(RoomAppSetting(key, value))
    }

    override suspend fun listFeatureRecords(feature: LifelogFeature?): List<FeatureRecord> {
        val rows = if (feature == null) dao.listFeatureRecords()
        else dao.listFeatureRecords(feature.name)
        return rows.map {
            FeatureRecord(
                id = it.id,
                feature = LifelogFeature.valueOf(it.featureKey),
                title = it.title,
                body = it.body,
                createdAt = Instant.parse(it.createdAt),
                targetDate = it.targetDate,
                status = it.status,
                tags = RoomTagCodec.decode(it.encodedTags)
            )
        }
    }

    override suspend fun saveFeatureRecord(record: FeatureRecord) {
        dao.saveFeatureRecord(
            RoomFeatureRecord(
                id = record.id,
                featureKey = record.feature.name,
                title = record.title,
                body = record.body,
                createdAt = record.createdAt.toString(),
                targetDate = record.targetDate,
                status = record.status,
                encodedTags = RoomTagCodec.encode(record.tags)
            )
        )
    }

    override suspend fun deleteFeatureRecord(id: String) = dao.deleteFeatureRecord(id)

    override fun close() = database.close()

    private companion object {
        const val LEGACY_DATABASE_NAME = "lifelog.db"
        const val LEGACY_IMPORT_MARKER = "migration.androidSqlDelightToRoom.v1"
    }
}

private val ROOM_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("CREATE TABLE IF NOT EXISTS media_attachment (id TEXT NOT NULL, diary_entry_id TEXT NOT NULL, metadata_ciphertext BLOB NOT NULL, created_at TEXT NOT NULL, PRIMARY KEY(id))")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_media_attachment_diary_entry_id ON media_attachment(diary_entry_id)")
    }
}

object LifelogRoomDatabaseProvider {
    @Volatile private var instance: LifelogRoomDatabase? = null

    fun get(context: Context): LifelogRoomDatabase {
        return instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LifelogRoomDatabase::class.java,
                "lifelog-room.db"
            ).addMigrations(ROOM_MIGRATION_1_2)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
                .also { instance = it }
        }
    }
}

actual fun createDiaryRepository(context: Any?): ManagedDiaryRepository {
    val appContext = (context as? Context)?.applicationContext
        ?: error("Android Context is required to open the Room database.")
    val database = LifelogRoomDatabaseProvider.get(appContext)
    return AndroidRoomDiaryRepository(database, appContext)
}

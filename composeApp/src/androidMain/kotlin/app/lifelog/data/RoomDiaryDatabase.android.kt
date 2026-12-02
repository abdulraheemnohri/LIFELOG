package app.lifelog.data

import android.content.Context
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
import app.lifelog.domain.DiaryEntry
import app.lifelog.domain.FeatureRecord
import app.lifelog.domain.LifelogFeature
import app.lifelog.domain.Mood
import kotlinx.datetime.Instant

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

    @Query("SELECT * FROM app_setting")
    suspend fun listSettings(): List<RoomAppSetting>

    @Upsert
    suspend fun saveSetting(setting: RoomAppSetting)
}

@Database(
    entities = [RoomDiaryEntry::class, RoomFeatureRecord::class, RoomAppSetting::class],
    version = 1,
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
    private val database: LifelogRoomDatabase
) : ManagedDiaryRepository {
    override val storageEngine: String = "Android Room · lifelog-room.db"
    private val dao = database.diaryDao()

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
}

actual fun createDiaryRepository(context: Any?): ManagedDiaryRepository {
    val appContext = (context as? Context)?.applicationContext
        ?: error("Android Context is required to open the Room database.")
    val database = Room.databaseBuilder(
        appContext,
        LifelogRoomDatabase::class.java,
        "lifelog-room.db"
    ).setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()
    return AndroidRoomDiaryRepository(database)
}

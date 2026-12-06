package app.ridge.launcher.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * One thing a profile was watching or listening to, recorded from the app's media session.
 * Keyed by profile, app and title, so playing it again updates the same card.
 * An empty title marks "Ridge opened this app" instead (see [isOpened]).
 */
@Entity(tableName = "history", primaryKeys = ["profileId", "packageName", "title"])
data class HistoryItem(
    val profileId: String,
    val packageName: String,
    val title: String,
    val subtitle: String?,
    /** A local file under filesDir/art, or null when the app published no artwork we could read. */
    val artPath: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    /**
     * Nearly done counts as finished and drops off the shelf (an Up next card follows for an episode).
     * 90%, as for Trakt: people stop when the credits start, 3 minutes before the end of a 44-minute
     * episode is 93%, which 95% missed (The Orville on Disney+, 6 December).
     */
    val finished: Boolean get() = durationMs > 0 && progress >= 0.9f
    /**
     * When Ridge last opened the app, not a show. Apps that publish no media session (Channel 4, ITVX)
     * get a plain "opened" card from this, which opens the app at its own continue-watching row.
     */
    val isOpened: Boolean get() = title.isEmpty()

    companion object {
        fun opened(profileId: String, pkg: String, at: Long) =
            HistoryItem(profileId, pkg, title = "", subtitle = null, artPath = null, positionMs = 0, durationMs = 0, updatedAt = at)
    }
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: HistoryItem)

    @Query("SELECT * FROM history WHERE profileId = :profileId AND packageName = :pkg AND title = :title")
    suspend fun find(profileId: String, pkg: String, title: String): HistoryItem?

    @Query("SELECT * FROM history WHERE profileId = :profileId ORDER BY updatedAt DESC LIMIT 60")
    fun observe(profileId: String): Flow<List<HistoryItem>>

    @Query("DELETE FROM history WHERE profileId = :profileId AND packageName = :pkg AND title = :title")
    suspend fun remove(profileId: String, pkg: String, title: String)

    @Query("DELETE FROM history WHERE profileId = :profileId")
    suspend fun clear(profileId: String)

    @Query("DELETE FROM history WHERE profileId NOT IN (:keep)")
    suspend fun deleteOtherProfiles(keep: List<String>)
}

@Database(entities = [HistoryItem::class], version = 1, exportSchema = false)
abstract class RidgeDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao

    companion object {
        @Volatile private var instance: RidgeDatabase? = null

        fun get(context: Context): RidgeDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RidgeDatabase::class.java, "ridge.db")
                .build().also { instance = it }
        }
    }
}

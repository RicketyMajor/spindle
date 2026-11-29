package dev.ricketymajor.spindle.library

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TrackDao {
    @Query("SELECT * FROM track")
    abstract fun all(): Flow<List<Track>>

    @Query("SELECT path, size, mtime FROM track")
    abstract suspend fun stamps(): List<FileStamp>

    @Upsert
    abstract suspend fun upsert(tracks: List<Track>)

    @Query("DELETE FROM track WHERE path IN (:paths)")
    abstract suspend fun delete(paths: List<String>)

    /** One transaction per scan: the lists change once, when the scan ends (decision 10). */
    @Transaction
    open suspend fun apply(read: List<Track>, gone: List<String>) {
        upsert(read)
        gone.chunked(500).forEach { delete(it) } // SQLite caps bound variables
    }
}

/** A rebuildable index (design: no album or genre tables; `Catalog` derives them in memory). */
@Database(entities = [Track::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao
}

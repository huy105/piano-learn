package com.example.pianoapp.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Một bài trong thư viện, kèm cài đặt luyện tập riêng của bài. */
@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val composer: String?,
    /** Tên enum `ScoreFormat` */
    val format: String,
    /** Đường dẫn file đã copy vào bộ nhớ riêng của app */
    val filePath: String,
    val originalFileName: String,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
    val tempoRatio: Double = 1.0,
    /** Tên enum `HandSelection` */
    val hands: String = "BOTH",
    val loopStart: Int? = null,
    val loopEnd: Int? = null,
)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY COALESCE(lastPlayedAt, addedAt) DESC")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun get(id: Long): SongEntity?

    @Insert
    suspend fun insert(song: SongEntity): Long

    @Query("DELETE FROM songs WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE songs SET tempoRatio = :ratio, hands = :hands, loopStart = :loopStart, loopEnd = :loopEnd WHERE id = :id")
    suspend fun updateSettings(id: Long, ratio: Double, hands: String, loopStart: Int?, loopEnd: Int?)

    @Query("UPDATE songs SET lastPlayedAt = :time WHERE id = :id")
    suspend fun markPlayed(id: Long, time: Long)
}

@Database(entities = [SongEntity::class], version = 1, exportSchema = true)
abstract class SongDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao

    companion object {
        fun create(context: Context): SongDatabase =
            Room.databaseBuilder(context, SongDatabase::class.java, "songs.db").build()
    }
}

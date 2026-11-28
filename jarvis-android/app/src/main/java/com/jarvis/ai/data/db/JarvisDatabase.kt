package com.jarvis.ai.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "memories", indices = [Index(value = ["key"], unique = true)])
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val value: String,
    /** "preference", "fact" or "system" (language / voice choices). */
    val category: String = "fact",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "messages", indices = [Index("timestamp")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "user" or "jarvis". */
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "action_log", indices = [Index("timestamp")])
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tool: String,
    val args: String,
    val success: Boolean,
    val message: String,
    val source: String,
    val verified: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "command_stats")
data class CommandStatEntity(
    @PrimaryKey val command: String,
    val count: Int,
    val lastUsed: Long,
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun all(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE key = :key LIMIT 1")
    suspend fun byKey(key: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memories WHERE key LIKE '%' || :fragment || '%'")
    suspend fun deleteMatching(fragment: String): Int

    @Query("DELETE FROM memories")
    suspend fun clear()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM (SELECT * FROM messages ORDER BY timestamp DESC LIMIT :limit) ORDER BY timestamp ASC")
    fun observeRecent(limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM (SELECT * FROM messages ORDER BY timestamp DESC LIMIT :limit) ORDER BY timestamp ASC")
    suspend fun recent(limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("DELETE FROM messages WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Dao
interface ActionLogDao {
    @Query("SELECT * FROM action_log ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ActionLogEntity>>

    @Insert
    suspend fun insert(entry: ActionLogEntity): Long

    @Query("DELETE FROM action_log WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM action_log")
    suspend fun clear()
}

@Dao
interface CommandStatDao {
    @Query("SELECT * FROM command_stats ORDER BY count DESC, lastUsed DESC LIMIT :limit")
    fun observeTop(limit: Int): Flow<List<CommandStatEntity>>

    @Query("INSERT OR IGNORE INTO command_stats(command, count, lastUsed) VALUES(:command, 0, :now)")
    suspend fun ensure(command: String, now: Long)

    @Query("UPDATE command_stats SET count = count + 1, lastUsed = :now WHERE command = :command")
    suspend fun bump(command: String, now: Long)

    @Query("DELETE FROM command_stats WHERE command = :command")
    suspend fun delete(command: String)

    @Query("DELETE FROM command_stats")
    suspend fun clear()
}

@Database(
    entities = [MemoryEntity::class, MessageEntity::class, ActionLogEntity::class, CommandStatEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun memories(): MemoryDao
    abstract fun messages(): MessageDao
    abstract fun actions(): ActionLogDao
    abstract fun commands(): CommandStatDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): JarvisDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, JarvisDatabase::class.java)
            else Room.databaseBuilder(context, JarvisDatabase::class.java, "jarvis.db"))
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}

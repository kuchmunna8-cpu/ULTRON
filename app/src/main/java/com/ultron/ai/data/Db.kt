package com.ultron.ai.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val fromUser: Boolean,
    val time: Long = System.currentTimeMillis()
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val time: Long = System.currentTimeMillis()
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val time: Long = System.currentTimeMillis()
)

@Entity(tableName = "snippets")
data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val language: String,
    val code: String,
    val time: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val triggerAt: Long,
    val done: Boolean = false
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM (SELECT * FROM messages ORDER BY id DESC LIMIT 200) ORDER BY id ASC")
    fun recent(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY id DESC LIMIT :n")
    suspend fun last(n: Int): List<MessageEntity>

    @Insert suspend fun insert(m: MessageEntity): Long
    @Query("DELETE FROM messages") suspend fun clear()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY time DESC") fun all(): Flow<List<NoteEntity>>
    @Insert suspend fun insert(n: NoteEntity): Long
    @Update suspend fun update(n: NoteEntity)
    @Delete suspend fun delete(n: NoteEntity)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY time DESC") fun all(): Flow<List<MemoryEntity>>
    @Query("SELECT * FROM memories ORDER BY time DESC") suspend fun allOnce(): List<MemoryEntity>
    @Insert suspend fun insert(m: MemoryEntity): Long
    @Delete suspend fun delete(m: MemoryEntity)
    @Query("DELETE FROM memories") suspend fun clear()
}

@Dao
interface SnippetDao {
    @Query("SELECT * FROM snippets ORDER BY time DESC") fun all(): Flow<List<SnippetEntity>>
    @Insert suspend fun insert(s: SnippetEntity): Long
    @Delete suspend fun delete(s: SnippetEntity)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY triggerAt ASC") fun all(): Flow<List<ReminderEntity>>
    @Insert suspend fun insert(r: ReminderEntity): Long
    @Delete suspend fun delete(r: ReminderEntity)
    @Query("UPDATE reminders SET done = 1 WHERE id = :id") suspend fun markDone(id: Long)
}

@Database(
    entities = [MessageEntity::class, NoteEntity::class, MemoryEntity::class, SnippetEntity::class, ReminderEntity::class],
    version = 1, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun notes(): NoteDao
    abstract fun memories(): MemoryDao
    abstract fun snippets(): SnippetDao
    abstract fun reminders(): ReminderDao
}

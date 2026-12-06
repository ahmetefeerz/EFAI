package app.efai.core.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Text columns marked (enc) hold [app.efai.core.data.crypto.ContentCipher] output, never plaintext. */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,           // (enc)
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean,
    val archived: Boolean,
    val savedAsPlanet: Boolean,
    val mode: String,
    val tier: String,
    val orbitSeed: Long,
    val originConversationId: String?,
    val originExcerpt: String?,  // (enc)
    val draft: String,           // (enc)
)

@Entity(tableName = "messages", indices = [Index("conversationId")])
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,         // (enc)
    val createdAt: Long,
    val status: String,
    val task: String,
    val modelRole: String?,
    val errorCode: String?,
    val starred: Boolean,
    val objectId: String?,
)

@Entity(tableName = "live_objects")
data class LiveObjectEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,           // (enc)
    val payload: String,         // (enc)
    val conversationId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey val id: String,
    val text: String,            // (enc)
    val createdAt: Long,
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observe(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations")
    suspend fun all(): List<ConversationEntity>

    @Upsert
    suspend fun upsert(c: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    fun observe(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    suspend fun list(conversationId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE starred = 1 ORDER BY createdAt DESC")
    fun observeStarred(): Flow<List<MessageEntity>>

    @Query("SELECT conversationId, content, MIN(createdAt) AS createdAt FROM messages WHERE role = 'USER' GROUP BY conversationId")
    suspend fun firstUserMessages(): List<FirstMessageRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(m: MessageEntity)

    @Query("UPDATE messages SET content = :content, status = :status, modelRole = COALESCE(:modelRole, modelRole), errorCode = :errorCode WHERE id = :id")
    suspend fun update(id: String, content: String, status: String, modelRole: String?, errorCode: String?)

    @Query("UPDATE messages SET starred = :starred WHERE id = :id")
    suspend fun setStarred(id: String, starred: Boolean)

    @Query("UPDATE messages SET objectId = :objectId WHERE id = :id")
    suspend fun setObject(id: String, objectId: String?)

    @Query("UPDATE messages SET status = 'FAILED', errorCode = 'INTERRUPTED' WHERE status = 'STREAMING'")
    suspend fun failInterrupted(): Int

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteFor(conversationId: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}

data class FirstMessageRow(val conversationId: String, val content: String, val createdAt: Long)

@Dao
interface LiveObjectDao {
    @Query("SELECT * FROM live_objects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<LiveObjectEntity>>

    @Query("SELECT * FROM live_objects WHERE id = :id")
    fun observe(id: String): Flow<LiveObjectEntity?>

    @Query("SELECT * FROM live_objects")
    suspend fun all(): List<LiveObjectEntity>

    @Upsert
    suspend fun upsert(o: LiveObjectEntity)

    @Query("DELETE FROM live_objects WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM live_objects WHERE conversationId = :conversationId")
    suspend fun deleteFor(conversationId: String)

    @Query("DELETE FROM live_objects")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_notes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoryNoteEntity>>

    @Query("SELECT * FROM memory_notes ORDER BY createdAt DESC")
    suspend fun all(): List<MemoryNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(n: MemoryNoteEntity)

    @Query("DELETE FROM memory_notes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memory_notes")
    suspend fun deleteAll()
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, LiveObjectEntity::class, MemoryNoteEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class EfAiDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun objects(): LiveObjectDao
    abstract fun memory(): MemoryDao
}

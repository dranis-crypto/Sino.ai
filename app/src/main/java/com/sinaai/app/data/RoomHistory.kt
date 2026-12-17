package com.sinaai.app.data

import androidx.room.*
import com.sinaai.app.domain.Message
import com.sinaai.app.memory.*
import kotlinx.coroutines.flow.map

@Entity(tableName = "conversations")
data class ConversationRow(@PrimaryKey val id: String, val title: String, val updatedAt: Long)

@Entity(tableName = "messages", primaryKeys = ["conversationId", "id"], foreignKeys = [ForeignKey(
    entity = ConversationRow::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)])
data class MessageRow(val conversationId: String, val id: Long, val fromUser: Boolean, val text: String)

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC") fun observe(): kotlinx.coroutines.flow.Flow<List<ConversationRow>>
    @Query("SELECT * FROM messages WHERE conversationId = :c ORDER BY id") suspend fun load(c: String): List<MessageRow>
    @Upsert suspend fun upsert(row: ConversationRow)
    @Insert suspend fun insert(rows: List<MessageRow>)
    @Query("DELETE FROM messages WHERE conversationId = :c") suspend fun clear(c: String)
    @Query("DELETE FROM conversations WHERE id = :c") suspend fun delete(c: String)
}

/** Version 1 schema. Future versions must add Migrations; never use destructive fallback. */
@Database(entities = [ConversationRow::class, MessageRow::class], version = 1)
abstract class ChatDatabase : RoomDatabase() { abstract fun dao(): ChatDao }

class RoomHistory(private val db: ChatDatabase) : ConversationHistoryRepository {
    private val dao = db.dao()
    override fun observe() = dao.observe().map { rows -> rows.map { ConversationSummary(it.id, it.title) } }
    override suspend fun load(conversationId: String) = dao.load(conversationId).map { Message(it.id, it.fromUser, it.text) }
    override suspend fun delete(conversationId: String) = dao.delete(conversationId)
    override suspend fun save(conversationId: String, messages: List<Message>) = db.withTransaction {
        dao.upsert(ConversationRow(conversationId, messages.firstOrNull()?.text.orEmpty().take(40), System.currentTimeMillis()))
        dao.clear(conversationId)
        dao.insert(messages.map { MessageRow(conversationId, it.id, it.fromUser, it.text) })
    }
}

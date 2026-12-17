package com.sinaai.app.memory

import com.sinaai.app.domain.Message
import kotlinx.coroutines.flow.Flow

data class ConversationSummary(val id: String, val title: String)
interface ConversationHistoryRepository {
    fun observe(): Flow<List<ConversationSummary>>
    suspend fun save(conversationId: String, messages: List<Message>)
    suspend fun load(conversationId: String): List<Message>
    suspend fun delete(conversationId: String)
}
/** Not implemented yet. Never sent to cloud automatically. */
interface LongTermMemoryRepository {
    suspend fun remember(fact: String)
    suspend fun all(): List<String>
    suspend fun clear()
}

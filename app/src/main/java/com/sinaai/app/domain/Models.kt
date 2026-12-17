package com.sinaai.app.domain

import kotlinx.coroutines.flow.Flow

data class Message(val id: Long, val fromUser: Boolean, val text: String)
enum class AiMode { CLOUD, LOCAL, AUTO }
enum class AiError { NOT_CONFIGURED, LOCAL_UNAVAILABLE, OFFLINE, SERVER_UNAVAILABLE, AUTH, RATE_LIMIT, API, INVALID_RESPONSE, UNEXPECTED }
class AiException(val error: AiError) : Exception(error.name)

interface AiProvider {
    val isAvailable: Boolean
    /** Emits response chunks. [context] ends with the newest user message. */
    fun respond(context: List<Message>): Flow<String>
}

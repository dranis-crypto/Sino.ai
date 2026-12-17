package com.sinaai.app.presentation

import com.sinaai.app.domain.*
import com.sinaai.app.memory.ConversationHistoryRepository
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*

data class ChatState(
    val id: String = UUID.randomUUID().toString(),
    val messages: List<Message> = emptyList(),
    val loading: Boolean = false,
    val error: AiError? = null,
    val retries: Int = 0
)

/** Chat logic without Android dependencies, so it can be unit tested. Call from one thread. */
class ChatSession(
    private val scope: CoroutineScope,
    private val history: ConversationHistoryRepository,
    private val respond: (List<Message>) -> Flow<String>,
    private val onFailure: () -> Unit = {}
) {
    private val _state = MutableStateFlow(ChatState())
    val state = _state.asStateFlow()
    var job: Job? = null
        private set
    private val writes = Mutex()

    private fun persist(id: String, messages: List<Message>) {
        scope.launch { writes.withLock { history.save(id, messages) } }
    }

    fun send(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty() || _state.value.loading) return false
        val old = _state.value.messages
        request(old + Message((old.maxOfOrNull { it.id } ?: -1L) + 1, true, clean), 0)
        return true
    }

    fun retry() {
        val s = _state.value
        val upToUser = s.messages.dropLastWhile { !it.fromUser }
        if (!s.loading && s.retries < 3 && upToUser.isNotEmpty()) request(upToUser, s.retries + 1)
    }

    /** Messages before the reply being streamed; a partial reply is dropped back to this. */
    private var base: List<Message> = emptyList()

    private fun request(messages: List<Message>, retries: Int) {
        val id = _state.value.id
        base = messages
        _state.update { it.copy(messages = messages, loading = true, error = null, retries = retries) }
        persist(id, messages)
        job = scope.launch {
            var reply = ""
            var failed = false
            respond(messages)
                .catch { e ->
                    failed = true
                    // A failed partial reply must not reach history or the next request.
                    _state.update { it.copy(messages = messages, error = (e as? AiException)?.error ?: AiError.UNEXPECTED) }
                    onFailure()
                }
                .collect { chunk ->
                    reply += chunk
                    _state.update { it.copy(messages = messages + Message(messages.last().id + 1, false, reply)) }
                }
            // Only complete replies are stored.
            if (!failed && reply.isNotEmpty()) persist(id, _state.value.messages)
            _state.update { it.copy(loading = false) }
        }
    }

    fun stop() {
        job?.cancel()
        // Drop the stopped partial reply so it is never sent or saved as a complete answer.
        _state.update { if (it.loading) it.copy(messages = base, loading = false) else it }
    }

    fun newConversation() {
        job?.cancel()
        _state.value = ChatState()
    }

    fun open(id: String) {
        job?.cancel()
        _state.value = ChatState(id = id, loading = true)
        job = scope.launch {
            val loaded = writes.withLock { history.load(id) }
            _state.value = ChatState(id = id, messages = loaded)
        }
    }

    fun delete(id: String) {
        if (id == _state.value.id) newConversation()
        scope.launch { writes.withLock { history.delete(id) } }
    }
}

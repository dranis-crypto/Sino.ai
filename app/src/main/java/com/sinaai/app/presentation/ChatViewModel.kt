package com.sinaai.app.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sinaai.app.core.SinaApp
import com.sinaai.app.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class CloudStatus(val checking: Boolean = false, val connected: Boolean = false, val error: AiError? = null)

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as SinaApp
    val settings = container.config
    val conversations = container.history.observe()
    private val _status = MutableStateFlow(CloudStatus())
    val status = _status.asStateFlow()
    private var checking: Job? = null
    val session = ChatSession(viewModelScope, container.history,
        { container.chat.respond(settings.value?.mode ?: AiMode.AUTO, it) }, ::check)

    init {
        viewModelScope.launch {
            settings.filterNotNull().first()
            check()
            val latest = conversations.first().firstOrNull()
            if (latest != null && session.state.value.messages.isEmpty()) session.open(latest.id)
        }
    }

    /** "Connected" only after the server answered the health request. */
    fun check() {
        checking?.cancel()
        checking = viewModelScope.launch {
            _status.value = CloudStatus(checking = true)
            val error = container.cloud.check()
            _status.value = CloudStatus(connected = error == null, error = error)
        }
    }

    fun setMode(mode: AiMode) { viewModelScope.launch { container.settings.setMode(mode) } }

    fun saveCloud(endpoint: String, token: String) {
        viewModelScope.launch {
            val old = settings.value
            val url = endpoint.trim()
            // A stored token is never sent to a different server.
            val secret = token.trim().ifEmpty { if (url == old?.endpoint) old.token else "" }
            container.settings.setCloud(url, secret)
            // Wait for the saved URL to reach the flow, but never forever (a token that fails to decrypt reads back blank).
            withTimeoutOrNull(5_000) { settings.first { it?.endpoint == url && it.token == secret } }
            check()
        }
    }
}

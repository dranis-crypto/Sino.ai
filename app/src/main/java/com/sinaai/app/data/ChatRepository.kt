package com.sinaai.app.data

import com.sinaai.app.ai.AiRouter
import com.sinaai.app.domain.*

class ChatRepository(private val router: AiRouter) {
    fun isConnected(mode: AiMode) = router.isAvailable(mode)
    /** Short-term memory: the last 20 messages of the current conversation. */
    fun respond(mode: AiMode, messages: List<Message>) = router.respond(mode, messages.takeLast(20))
}

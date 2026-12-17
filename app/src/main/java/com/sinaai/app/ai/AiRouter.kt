package com.sinaai.app.ai

import com.sinaai.app.domain.*
import kotlinx.coroutines.flow.*

class AiRouter(private val cloud: AiProvider, private val local: AiProvider) {
    val anyAvailable get() = cloud.isAvailable || local.isAvailable
    fun isAvailable(mode: AiMode) = when (mode) {
        AiMode.CLOUD -> cloud.isAvailable
        AiMode.LOCAL -> local.isAvailable
        AiMode.AUTO -> anyAvailable
    }
    /** AUTO prefers cloud, and falls back only to a working local model, before any text arrived. */
    fun respond(mode: AiMode, context: List<Message>): Flow<String> = when (mode) {
        AiMode.CLOUD -> cloud.respond(context)
        AiMode.LOCAL -> local.respond(context)
        AiMode.AUTO -> flow {
            var started = false
            try {
                cloud.respond(context).collect { started = true; emit(it) }
            } catch (e: AiException) {
                if (started || !local.isAvailable) throw e
                emitAll(local.respond(context))
            }
        }
    }
}

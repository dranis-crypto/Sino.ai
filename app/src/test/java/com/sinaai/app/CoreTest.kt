package com.sinaai.app

import com.sinaai.app.ai.*
import com.sinaai.app.domain.*
import com.sinaai.app.memory.*
import com.sinaai.app.presentation.ChatSession
import kotlinx.coroutines.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.*
import org.junit.Assert.assertEquals
import org.junit.Test

class CoreTest {
    private val hi = listOf(Message(0, true, "hi"))
    private fun result(p: AiProvider) = runBlocking {
        try { p.respond(hi).toList().joinToString("") } catch (e: AiException) { e.error.name }
    }
    /**
     * Answers one HTTP request with [code] and [body]. A plain socket, because com.sun.net.httpserver
     * is not on the Android unit-test compile classpath.
     */
    private fun served(code: Int, body: String = "", type: String = "application/json"): String {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val thread = thread {
            runCatching {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    var length = 0
                    while (true) {
                        val line = input.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) length = line.substringAfter(":").trim().toInt()
                    }
                    repeat(length) { input.read() }
                    val bytes = body.toByteArray()
                    val head = "HTTP/1.1 $code X\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
                }
            }
        }
        return try {
            result(CloudAiProvider({ "http://127.0.0.1:" + server.localPort }, allowed = { true }))
        } finally { server.close(); thread.join(2_000) }
    }
    private fun fake(available: Boolean, block: () -> Flow<String>) = object : AiProvider {
        override val isAvailable = available
        override fun respond(context: List<Message>) = block()
    }

    @Test fun httpErrors() {
        assertEquals("AUTH", served(401))
        assertEquals("RATE_LIMIT", served(429))
        assertEquals("SERVER_UNAVAILABLE", served(503))
        assertEquals("INVALID_RESPONSE", served(200, "nope"))
    }
    @Test fun replies() {
        assertEquals("ok", served(200, "{\"reply\":\"ok\"}"))
        val part = "data: {\"delta\":\"a\"}\n\n"
        assertEquals("aa", served(200, part + part + "data: [DONE]\n\n", "text/event-stream"))
        assertEquals("INVALID_RESPONSE", served(200, part, "text/event-stream"))
    }
    @Test fun configuration() {
        assertEquals("NOT_CONFIGURED", result(CloudAiProvider({ "http://insecure" })))
        assertEquals("OFFLINE", result(CloudAiProvider({ "https://x.invalid" }, isOnline = { false })))
        assertEquals("LOCAL_UNAVAILABLE", result(LocalAiProvider()))
    }
    @Test fun autoFallback() {
        val down = fake(true) { flow { throw AiException(AiError.SERVER_UNAVAILABLE) } }
        fun auto(local: AiProvider) = fake(true) { AiRouter(down, local).respond(AiMode.AUTO, hi) }
        assertEquals("local", result(auto(fake(true) { flowOf("local") })))
        assertEquals("SERVER_UNAVAILABLE", result(auto(LocalAiProvider())))
    }
    @Test fun sessionSendStopRetry() = runBlocking {
        val saved = mutableMapOf<String, List<Message>>()
        val store = object : ConversationHistoryRepository {
            override fun observe() = flowOf(emptyList<ConversationSummary>())
            override suspend fun save(conversationId: String, messages: List<Message>) { saved[conversationId] = messages }
            override suspend fun load(conversationId: String) = saved[conversationId].orEmpty()
            override suspend fun delete(conversationId: String) { saved.remove(conversationId) }
        }
        val session = ChatSession(this, store, { flow { emit("a"); awaitCancellation() } })
        assertEquals(false, session.send("  "))
        assertEquals(true, session.send("hi"))
        assertEquals(false, session.send("again"))
        delay(50)
        session.stop()
        assertEquals(false, session.state.value.loading)
        // The partial "a" is dropped from the screen state as well as from history.
        assertEquals(1, session.state.value.messages.size)
        assertEquals(1, saved.values.single().size)
        session.retry()
        assertEquals(1, session.state.value.retries)
        session.stop()
    }
    @Test fun health() = runBlocking {
        assertEquals(AiError.NOT_CONFIGURED, CloudAiProvider({ "" }).check())
        val dead = CloudAiProvider({ "http://127.0.0.1:1" }, allowed = { true })
        assertEquals(AiError.SERVER_UNAVAILABLE, dead.check())
    }
    @Test fun modelCheck() {
        val file = File.createTempFile("model", ".gguf").apply { writeText("GGUF1234"); deleteOnExit() }
        assertEquals(ModelStatus.OK, ModelManager.check(file, 100))
        assertEquals(ModelStatus.LOW_MEMORY, ModelManager.check(file, 1))
        assertEquals(ModelStatus.MISSING, ModelManager.check(null, 100))
    }
}
